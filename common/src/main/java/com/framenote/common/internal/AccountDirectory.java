package com.framenote.common.internal;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** Consulta de cuentas en el servicio de identidad: nombres para mostrar autores y búsqueda por correo. */
public interface AccountDirectory {
    record AccountSummary(String id, String name, String email) {}

    Map<String, AccountSummary> byIds(Collection<String> ids);

    Optional<AccountSummary> byEmail(String email);

    default String name(String id) {
        AccountSummary account = byIds(java.util.List.of(id)).get(id);
        return account == null ? "Cuenta" : account.name();
    }

    default Map<String, String> names(Collection<String> ids) {
        Map<String, String> names = new java.util.HashMap<>();
        byIds(ids).forEach((id, account) -> names.put(id, account.name()));
        return names;
    }
}
