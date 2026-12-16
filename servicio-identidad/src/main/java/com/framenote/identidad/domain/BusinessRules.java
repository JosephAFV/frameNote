package com.framenote.identidad.domain;

import com.framenote.common.domain.RuleViolationException;
import com.framenote.common.domain.Texts;
import java.nio.charset.StandardCharsets;

/** Reglas de las cuentas. Independientes de HTTP, de Spring y de la base de datos. */
public final class BusinessRules {
    public static final int MIN_PASSWORD_LENGTH = 10;
    /** BCrypt solo considera los primeros 72 bytes. */
    public static final int MAX_PASSWORD_LENGTH = 72;

    private BusinessRules() {}

    public static void validPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH)
            throw new RuleViolationException("La contraseña debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres");
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_LENGTH)
            throw new RuleViolationException("La contraseña es demasiado larga");
    }

    public static String validName(String value, String field) {
        return Texts.validName(value, field);
    }

    public static String normalizeEmail(String email) {
        return Texts.normalizeEmail(email);
    }
}
