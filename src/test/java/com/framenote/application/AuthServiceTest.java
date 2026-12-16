package com.framenote.application;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.application.Views.Session;
import com.framenote.application.port.AccessTokenIssuer;
import com.framenote.application.port.ExternalIdentityVerifier;
import com.framenote.domain.AuthenticationFailedException;
import com.framenote.domain.RuleViolationException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthServiceTest {
    private InMemory.Accounts accounts;
    private InMemory.Workspaces workspaces;
    private InMemory.RefreshTokens refreshTokens;
    private InMemory.Mailbox mailbox;
    private InMemory.MutableClock clock;
    private AuthService auth;
    private ExternalIdentityVerifier.ExternalIdentity googleIdentity;

    @BeforeEach
    void setUp() {
        accounts = new InMemory.Accounts();
        workspaces = new InMemory.Workspaces();
        refreshTokens = new InMemory.RefreshTokens();
        mailbox = new InMemory.Mailbox();
        clock = new InMemory.MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
        AccessTokenIssuer issuer = account -> new AccessTokenIssuer.IssuedToken("jwt-" + account.id, clock.instant().plusSeconds(900));
        ExternalIdentityVerifier google = new ExternalIdentityVerifier() {
            public boolean enabled() { return true; }
            public ExternalIdentity verify(String credential) {
                if (!"valid".equals(credential)) throw new AuthenticationFailedException("inválido");
                return googleIdentity;
            }
        };
        ApplicationSettings settings = new ApplicationSettings("http://localhost:3000", Duration.ofDays(30),
                Duration.ofMinutes(60), Duration.ofDays(7), Duration.ofHours(6));
        auth = new AuthService(accounts, workspaces, new InMemory.Memberships(), refreshTokens,
                new InMemory.OneTimeTokens(), new InMemory.PlainHasher(), issuer, google, mailbox,
                new InMemory.ImmediateTransactions(), settings, clock);
    }

    @Test
    void registerCreatesAccountWorkspaceAndSession() {
        Session session = auth.register("Ana@Example.com", "una-clave-segura", "Ana");
        assertNotNull(session.refreshToken());
        assertEquals("ana@example.com", accounts.findById(session.accountId()).orElseThrow().email);
        assertEquals("FREE", workspaces.findByOwnerId(session.accountId()).getFirst().plan);
        assertThrows(RuleViolationException.class, () -> auth.register("ana@example.com", "otra-clave-segura", "Ana"));
    }

    @Test
    void loginRejectsWrongPassword() {
        auth.register("ana@example.com", "una-clave-segura", "Ana");
        assertThrows(AuthenticationFailedException.class, () -> auth.login("ana@example.com", "incorrecta-123"));
        assertDoesNotThrow(() -> auth.login("ANA@example.com", "una-clave-segura"));
    }

    @Test
    void refreshRotatesAndDetectsReuse() {
        Session first = auth.register("ana@example.com", "una-clave-segura", "Ana");
        Session second = auth.refresh(first.refreshToken());
        assertNotEquals(first.refreshToken(), second.refreshToken());

        // Fuera del margen de gracia, reutilizar el token viejo revoca todas las sesiones.
        clock.now = clock.now.plusSeconds(60);
        assertThrows(AuthenticationFailedException.class, () -> auth.refresh(first.refreshToken()));
        assertThrows(AuthenticationFailedException.class, () -> auth.refresh(second.refreshToken()));
    }

    @Test
    void refreshTokenExpires() {
        Session session = auth.register("ana@example.com", "una-clave-segura", "Ana");
        clock.now = clock.now.plus(Duration.ofDays(31));
        assertThrows(AuthenticationFailedException.class, () -> auth.refresh(session.refreshToken()));
    }

    @Test
    void passwordResetWorksOnceAndClosesSessions() {
        Session session = auth.register("ana@example.com", "una-clave-segura", "Ana");
        auth.requestPasswordReset("ana@example.com");
        assertEquals(1, mailbox.sent.size());
        String body = mailbox.sent.getFirst()[2];
        String token = body.substring(body.indexOf("token=") + 6).split("\\s")[0];

        auth.resetPassword(token, "clave-nueva-segura");
        assertDoesNotThrow(() -> auth.login("ana@example.com", "clave-nueva-segura"));
        assertThrows(AuthenticationFailedException.class, () -> auth.resetPassword(token, "otra-clave-segura"));
        assertThrows(AuthenticationFailedException.class, () -> auth.refresh(session.refreshToken()));
    }

    @Test
    void unknownEmailDoesNotRevealAnything() {
        auth.requestPasswordReset("nadie@example.com");
        assertTrue(mailbox.sent.isEmpty());
    }

    @Test
    void googleCreatesOrLinksAccount() {
        auth.register("ana@example.com", "una-clave-segura", "Ana");
        googleIdentity = new ExternalIdentityVerifier.ExternalIdentity("google-123", "ana@example.com", true, "Ana G");
        Session session = auth.loginWithGoogle("valid");
        assertEquals("google-123", accounts.findById(session.accountId()).orElseThrow().googleSubject);
        assertEquals(1, accounts.rows.size(), "vincula la cuenta existente en vez de duplicarla");

        googleIdentity = new ExternalIdentityVerifier.ExternalIdentity("google-999", "luis@example.com", true, "Luis");
        Session created = auth.loginWithGoogle("valid");
        assertFalse(accounts.findById(created.accountId()).orElseThrow().hasPassword());
        assertThrows(AuthenticationFailedException.class, () -> auth.login("luis@example.com", "cualquier-clave"));
        assertThrows(AuthenticationFailedException.class, () -> auth.loginWithGoogle("falsificado"));
    }
}
