package com.framenote.common.domain;

import java.util.Locale;

/** Validaciones de texto compartidas por todos los servicios. */
public final class Texts {
    public static final int MAX_TEXT_LENGTH = 2000;
    public static final int MAX_NAME_LENGTH = 120;

    private Texts() {}

    public static String validName(String value, String field) {
        if (value == null || value.isBlank() || value.strip().length() > MAX_NAME_LENGTH)
            throw new RuleViolationException(field + " inválido: entre 1 y " + MAX_NAME_LENGTH + " caracteres");
        return value.strip();
    }

    public static String validText(String value) {
        if (value == null || value.isBlank() || value.length() > MAX_TEXT_LENGTH)
            throw new RuleViolationException("El texto debe tener entre 1 y " + MAX_TEXT_LENGTH + " caracteres");
        return value.strip();
    }

    public static String normalizeEmail(String email) {
        if (email == null) throw new RuleViolationException("Correo requerido");
        String value = email.strip().toLowerCase(Locale.ROOT);
        if (!value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$") || value.length() > 254)
            throw new RuleViolationException("Correo inválido");
        return value;
    }
}
