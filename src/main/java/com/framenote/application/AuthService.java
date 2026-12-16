package com.framenote.application;

import com.framenote.application.Views.Session;
import com.framenote.application.port.*;
import com.framenote.application.port.AccessTokenIssuer.IssuedToken;
import com.framenote.application.port.ExternalIdentityVerifier.ExternalIdentity;
import com.framenote.domain.*;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Registro, inicio de sesión (contraseña o Google), sesiones con refresh token rotativo y
 * recuperación de contraseña. No conoce JWT, BCrypt ni Google: usa los puertos.
 */
public class AuthService {
    /** Margen para dos pestañas que renuevan la sesión casi a la vez. */
    private static final Duration ROTATION_GRACE = Duration.ofSeconds(20);

    private final AccountStore accounts;
    private final WorkspaceStore workspaces;
    private final MembershipStore memberships;
    private final RefreshTokenStore refreshTokens;
    private final OneTimeTokenStore oneTimeTokens;
    private final PasswordHasher hasher;
    private final AccessTokenIssuer tokenIssuer;
    private final ExternalIdentityVerifier google;
    private final EmailSender email;
    private final TransactionEvents transactions;
    private final ApplicationSettings settings;
    private final Clock clock;

    public AuthService(AccountStore accounts, WorkspaceStore workspaces, MembershipStore memberships,
                       RefreshTokenStore refreshTokens, OneTimeTokenStore oneTimeTokens, PasswordHasher hasher,
                       AccessTokenIssuer tokenIssuer, ExternalIdentityVerifier google, EmailSender email,
                       TransactionEvents transactions, ApplicationSettings settings, Clock clock) {
        this.accounts = accounts;
        this.workspaces = workspaces;
        this.memberships = memberships;
        this.refreshTokens = refreshTokens;
        this.oneTimeTokens = oneTimeTokens;
        this.hasher = hasher;
        this.tokenIssuer = tokenIssuer;
        this.google = google;
        this.email = email;
        this.transactions = transactions;
        this.settings = settings;
        this.clock = clock;
    }

    public Session register(String rawEmail, String password, String name) {
        String normalized = BusinessRules.normalizeEmail(rawEmail);
        String cleanName = BusinessRules.validName(name, "Nombre");
        BusinessRules.validPassword(password);
        if (accounts.findByEmail(normalized).isPresent()) throw new RuleViolationException("Correo ya registrado");
        Account account = new Account();
        account.email = normalized;
        account.name = cleanName;
        account.passwordHash = hasher.hash(password);
        accounts.save(account);
        createPersonalWorkspace(account);
        return openSession(account);
    }

    public Session login(String rawEmail, String password) {
        String normalized;
        try {
            normalized = BusinessRules.normalizeEmail(rawEmail);
        } catch (RuleViolationException error) {
            throw new AuthenticationFailedException("Credenciales incorrectas");
        }
        Optional<Account> found = accounts.findByEmail(normalized);
        if (found.isEmpty()) {
            // Mismo costo de cálculo que una cuenta real para no revelar qué correos existen.
            hasher.matches(password == null ? "" : password, dummyHash());
            throw new AuthenticationFailedException("Credenciales incorrectas");
        }
        Account account = found.get();
        if (!account.hasPassword())
            throw new AuthenticationFailedException(
                    "Esta cuenta usa Google. Entra con Google o define una contraseña con «Olvidé mi contraseña».");
        if (password == null || !hasher.matches(password, account.passwordHash))
            throw new AuthenticationFailedException("Credenciales incorrectas");
        return openSession(account);
    }

    public boolean googleEnabled() {
        return google.enabled();
    }

    /** Inicia sesión con un ID token de Google. Crea la cuenta o vincula una existente con el mismo correo verificado. */
    public Session loginWithGoogle(String credential) {
        if (!google.enabled()) throw new RuleViolationException("El acceso con Google no está configurado");
        ExternalIdentity identity = google.verify(credential);
        if (!identity.emailVerified()) throw new AuthenticationFailedException("Google no verificó este correo");
        String normalized = BusinessRules.normalizeEmail(identity.email());
        Account account = accounts.findByGoogleSubject(identity.subject())
                .or(() -> accounts.findByEmail(normalized))
                .orElse(null);
        if (account == null) {
            account = new Account();
            account.email = normalized;
            account.name = identity.name() == null || identity.name().isBlank()
                    ? normalized.substring(0, normalized.indexOf('@')) : identity.name().strip();
            account.googleSubject = identity.subject();
            account.emailVerified = true;
            accounts.save(account);
            createPersonalWorkspace(account);
        } else {
            if (account.googleSubject != null && !account.googleSubject.equals(identity.subject()))
                throw new AuthenticationFailedException("El correo está vinculado a otra cuenta de Google");
            account.googleSubject = identity.subject();
            account.emailVerified = true;
            accounts.save(account);
        }
        return openSession(account);
    }

    /** Rota el refresh token. Reutilizar uno ya rotado revoca todas las sesiones de la cuenta. */
    public Session refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank())
            throw new AuthenticationFailedException("Sesión no iniciada");
        Instant now = clock.instant();
        RefreshToken current = refreshTokens.findByTokenHash(SecureTokens.hash(rawRefreshToken))
                .orElseThrow(() -> new AuthenticationFailedException("Sesión no válida"));
        if (current.revokedAt != null) {
            boolean recentRotation = current.replacedBy != null
                    && current.revokedAt.plus(ROTATION_GRACE).isAfter(now);
            if (!recentRotation && current.replacedBy != null) revokeAll(current.accountId);
            throw new AuthenticationFailedException("Sesión no válida");
        }
        if (!current.active(now)) throw new AuthenticationFailedException("La sesión expiró");
        Account account = accounts.findById(current.accountId)
                .orElseThrow(() -> new AuthenticationFailedException("Sesión no válida"));
        Session session = openSession(account);
        current.revokedAt = now;
        current.replacedBy = SecureTokens.hash(session.refreshToken());
        refreshTokens.save(current);
        return session;
    }

    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) return;
        refreshTokens.findByTokenHash(SecureTokens.hash(rawRefreshToken)).ifPresent(token -> {
            if (token.revokedAt == null) {
                token.revokedAt = clock.instant();
                refreshTokens.save(token);
            }
        });
    }

    /** Cierra todas las sesiones y abre una nueva (tras cambiar la contraseña, por ejemplo). */
    public Session restartSessions(String accountId) {
        revokeAll(accountId);
        return openSession(accounts.findById(accountId).orElseThrow(NotFoundException::new));
    }

    public void revokeAll(String accountId) {
        Instant now = clock.instant();
        for (RefreshToken token : refreshTokens.findByAccountIdAndRevokedAtIsNull(accountId)) {
            token.revokedAt = now;
            refreshTokens.save(token);
        }
    }

    /** Siempre responde igual para no revelar si el correo está registrado. */
    public void requestPasswordReset(String rawEmail) {
        String normalized;
        try {
            normalized = BusinessRules.normalizeEmail(rawEmail);
        } catch (RuleViolationException error) {
            return;
        }
        accounts.findByEmail(normalized).ifPresent(account -> {
            Instant now = clock.instant();
            for (OneTimeToken old : oneTimeTokens.findByAccountIdAndPurposeAndUsedAtIsNull(account.id, OneTimeToken.PASSWORD_RESET)) {
                old.usedAt = now;
                oneTimeTokens.save(old);
            }
            String raw = SecureTokens.generate();
            OneTimeToken token = new OneTimeToken();
            token.accountId = account.id;
            token.purpose = OneTimeToken.PASSWORD_RESET;
            token.tokenHash = SecureTokens.hash(raw);
            token.expiresAt = now.plus(settings.passwordResetTtl());
            oneTimeTokens.save(token);
            String link = settings.appUrl() + "/#/reset?token=" + raw;
            long minutes = settings.passwordResetTtl().toMinutes();
            transactions.afterCommit(() -> email.send(account.email, "Restablece tu contraseña de FrameNote",
                    "Hola " + account.name + ",\n\n"
                            + "Recibimos una solicitud para restablecer tu contraseña. Abre este enlace:\n\n"
                            + link + "\n\n"
                            + "El enlace vence en " + minutes + " minutos y solo puede usarse una vez.\n"
                            + "Si no lo solicitaste, ignora este correo.\n\n— FrameNote"));
        });
    }

    public void resetPassword(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) throw new AuthenticationFailedException("Enlace inválido");
        Instant now = clock.instant();
        OneTimeToken token = oneTimeTokens.findByTokenHash(SecureTokens.hash(rawToken))
                .filter(t -> OneTimeToken.PASSWORD_RESET.equals(t.purpose))
                .orElseThrow(() -> new AuthenticationFailedException("Enlace inválido o vencido"));
        if (!token.usable(now)) throw new AuthenticationFailedException("Enlace inválido o vencido");
        BusinessRules.validPassword(newPassword);
        Account account = accounts.findById(token.accountId).orElseThrow(NotFoundException::new);
        account.passwordHash = hasher.hash(newPassword);
        account.emailVerified = true;
        accounts.save(account);
        token.usedAt = now;
        oneTimeTokens.save(token);
        revokeAll(account.id);
    }

    /** Elimina refresh tokens vencidos. Lo ejecuta una tarea programada. */
    public int purgeExpiredSessions() {
        var expired = refreshTokens.findByExpiresAtBefore(clock.instant().minus(Duration.ofDays(1)));
        expired.forEach(refreshTokens::delete);
        return expired.size();
    }

    private Session openSession(Account account) {
        IssuedToken access = tokenIssuer.issue(account);
        String raw = SecureTokens.generate();
        RefreshToken refresh = new RefreshToken();
        refresh.accountId = account.id;
        refresh.tokenHash = SecureTokens.hash(raw);
        refresh.expiresAt = clock.instant().plus(settings.refreshTokenTtl());
        refreshTokens.save(refresh);
        return new Session(access.value(), access.expiresAt(), raw, refresh.expiresAt, account.id);
    }

    private void createPersonalWorkspace(Account account) {
        Workspace workspace = new Workspace();
        workspace.name = "Espacio de " + account.name;
        workspace.ownerId = account.id;
        workspace.applyPlan(Plan.FREE, null);
        workspaces.save(workspace);
        Membership membership = new Membership();
        membership.accountId = account.id;
        membership.workspaceId = workspace.id;
        membership.role = "OWNER";
        memberships.save(membership);
    }

    private volatile String dummyHash;

    /** Hash de una contraseña aleatoria, usado solo para igualar tiempos de respuesta. */
    private String dummyHash() {
        if (dummyHash == null) dummyHash = hasher.hash(SecureTokens.generate());
        return dummyHash;
    }
}
