package com.framenote.application;

import com.framenote.application.Views.Profile;
import com.framenote.application.port.AccountStore;
import com.framenote.application.port.PasswordHasher;
import com.framenote.domain.*;
import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Perfil de la cuenta autenticada y consulta de nombres para mostrar autores. */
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

    /** Nombre visible por identificador de cuenta. */
    public Map<String, String> names(Collection<String> ids) {
        if (ids.isEmpty()) return Map.of();
        return accounts.findAllById(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(a -> a.id, a -> a.name, (a, b) -> a));
    }

    Map<String, Account> byId(Collection<String> ids) {
        if (ids.isEmpty()) return Map.of();
        return accounts.findAllById(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(a -> a.id, Function.identity(), (a, b) -> a));
    }

    private Account account(String id) {
        return accounts.findById(id).orElseThrow(() -> new NotFoundException("Cuenta no encontrada"));
    }

    private static Profile toProfile(Account account) {
        return new Profile(account.id, account.email, account.name, account.hasPassword(),
                account.googleSubject != null, account.createdAt);
    }
}
