package com.framenote.identidad.application;

import com.framenote.identidad.application.Views.AccountSummary;
import com.framenote.identidad.application.Views.Profile;
import com.framenote.identidad.application.port.AccountStore;
import com.framenote.identidad.application.port.PasswordHasher;
import com.framenote.identidad.domain.*;
import com.framenote.common.domain.*;
import java.util.Collection;
import java.util.List;

/** Perfil de la cuenta autenticada y directorio de cuentas para los demás servicios. */
public class AccountService {
    private final AccountStore accounts;
    private final PasswordHasher hasher;

    public AccountService(AccountStore accounts, PasswordHasher hasher) {
        this.accounts = accounts;
        this.hasher = hasher;
    }

    public Profile profile(String user) {
        return toProfile(account(user));
    }

    public Profile rename(String user, String name) {
        Account account = account(user);
        account.name = BusinessRules.validName(name, "Nombre");
        return toProfile(accounts.save(account));
    }

    /**
     * Cambia la contraseña. Una cuenta creada con Google puede definir su primera contraseña sin la actual.
     * El llamador debe cerrar las demás sesiones (AuthService.revokeAll).
     */
    public void changePassword(String user, String currentPassword, String newPassword) {
        Account account = account(user);
        if (account.hasPassword() && (currentPassword == null || !hasher.matches(currentPassword, account.passwordHash)))
            throw new AuthenticationFailedException("La contraseña actual no es correcta");
        BusinessRules.validPassword(newPassword);
        account.passwordHash = hasher.hash(newPassword);
        accounts.save(account);
    }

    /** Nombre y correo de varias cuentas; lo usan los demás servicios para mostrar autores e integrantes. */
    public List<AccountSummary> summaries(Collection<String> ids) {
        if (ids.isEmpty()) return List.of();
        return accounts.findAllById(ids.stream().distinct().toList()).stream()
                .map(a -> new AccountSummary(a.id, a.name, a.email))
                .toList();
    }

    /** Busca una cuenta por correo (para agregar integrantes a un proyecto). */
    public AccountSummary byEmail(String rawEmail) {
        String email = BusinessRules.normalizeEmail(rawEmail);
        Account account = accounts.findByEmail(email).orElseThrow(() -> new NotFoundException("Cuenta no encontrada"));
        return new AccountSummary(account.id, account.name, account.email);
    }

    private Account account(String id) {
        return accounts.findById(id).orElseThrow(() -> new NotFoundException("Cuenta no encontrada"));
    }

    private static Profile toProfile(Account account) {
        return new Profile(account.id, account.email, account.name, account.hasPassword(),
                account.googleSubject != null, account.createdAt);
    }
}
