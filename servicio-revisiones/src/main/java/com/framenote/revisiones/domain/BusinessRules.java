package com.framenote.revisiones.domain;

import com.framenote.common.domain.RuleViolationException;
import com.framenote.common.domain.Texts;

/** Reglas de las observaciones: instante dentro del video, coordenadas relativas y flujo de seguimiento. */
public final class BusinessRules {
    public static final int MAX_TEXT_LENGTH = Texts.MAX_TEXT_LENGTH;
    public static final int MAX_GEOMETRY_LENGTH = 200_000;

    private BusinessRules() {}

    public static void validTimestamp(long ms, long durationMs) {
        if (durationMs <= 0 || ms < 0 || ms >= durationMs)
            throw new RuleViolationException("Instante fuera de la duración del video");
    }

    public static void validCoordinates(Double x, Double y) {
        if ((x == null) != (y == null)) throw new RuleViolationException("Ambas coordenadas deben existir");
        if (x != null && (!Double.isFinite(x) || !Double.isFinite(y) || x < 0 || x > 1 || y < 0 || y > 1))
            throw new RuleViolationException("Coordenadas fuera de 0..1");
    }

    public static String validText(String value) {
        return Texts.validText(value);
    }

    public static void validFeedbackTransition(String current, String next) {
        boolean good = switch (current) {
            case "PENDING" -> "IN_PROGRESS".equals(next) || "RESOLVED".equals(next);
            case "IN_PROGRESS" -> "RESOLVED".equals(next);
            case "RESOLVED" -> "REOPENED".equals(next);
            case "REOPENED" -> "IN_PROGRESS".equals(next) || "RESOLVED".equals(next);
            default -> false;
        };
        if (!good) throw new RuleViolationException("Transición de observación inválida");
    }
}
