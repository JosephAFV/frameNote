package com.framenote.domain;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reglas puras de dominio, independientes de HTTP, de Spring y de la base de datos. */
public final class BusinessRules {
    public static final int MAX_TEXT_LENGTH = 2000;
    public static final int MAX_NAME_LENGTH = 120;
    public static final int MIN_PASSWORD_LENGTH = 10;
    /** BCrypt solo considera los primeros 72 bytes. */
    public static final int MAX_PASSWORD_LENGTH = 72;
    public static final int MAX_GEOMETRY_LENGTH = 200_000;

    public static final Set<String> COLLABORATOR_ROLES = Set.of("EDITOR", "REVIEWER");

    private BusinessRules() {}

    public static void validTimestamp(long ms, long durationMs) {
        if (durationMs <= 0 || ms < 0 || ms >= durationMs)
            throw new RuleViolationException("Instante fuera de la duración del video");
    }

    public static void validQuota(long used, long reserved, long incoming, long max) {
        if (used < 0 || reserved < 0 || incoming <= 0 || max < 0 || used > max
                || reserved > max - used || incoming > max - used - reserved)
            throw new RuleViolationException("Cuota de almacenamiento excedida. Mejora tu plan para subir más videos.");
    }

    public static void validFileSize(long size, Plan plan) {
        if (size <= 0) throw new RuleViolationException("El archivo está vacío");
        if (size > plan.maxFileBytes())
            throw new RuleViolationException("El archivo supera el máximo de "
                    + (plan.maxFileBytes() / (1024 * 1024)) + " MiB del plan " + plan.displayName());
    }

    public static void validCoordinates(Double x, Double y) {
        if ((x == null) != (y == null)) throw new RuleViolationException("Ambas coordenadas deben existir");
        if (x != null && (!Double.isFinite(x) || !Double.isFinite(y) || x < 0 || x > 1 || y < 0 || y > 1))
            throw new RuleViolationException("Coordenadas fuera de 0..1");
    }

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

    public static void validPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH)
            throw new RuleViolationException("La contraseña debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres");
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_PASSWORD_LENGTH)
            throw new RuleViolationException("La contraseña es demasiado larga");
    }

    public static String normalizeEmail(String email) {
        if (email == null) throw new RuleViolationException("Correo requerido");
        String value = email.strip().toLowerCase(java.util.Locale.ROOT);
        if (!value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$") || value.length() > 254)
            throw new RuleViolationException("Correo inválido");
        return value;
    }

    public static boolean isEditable(String state) {
        return !"APPROVED".equals(state) && !"ARCHIVED".equals(state);
    }

    public static void requireEditable(String state) {
        if (!isEditable(state)) throw new RuleViolationException("Proyecto no editable: está aprobado o archivado");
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

    /** Transición de proyecto permitida y roles que pueden ejecutarla. */
    public record ProjectTransition(String from, String to, List<String> roles) {}

    private static final List<ProjectTransition> PROJECT_TRANSITIONS = List.of(
            new ProjectTransition("DRAFT", "EDITING", List.of("OWNER", "EDITOR")),
            new ProjectTransition("CHANGES_REQUESTED", "EDITING", List.of("OWNER", "EDITOR")),
            new ProjectTransition("EDITING", "IN_REVIEW", List.of("OWNER", "EDITOR")),
            new ProjectTransition("IN_REVIEW", "CHANGES_REQUESTED", List.of("OWNER", "REVIEWER")),
            new ProjectTransition("IN_REVIEW", "APPROVED", List.of("OWNER", "REVIEWER")),
            new ProjectTransition("APPROVED", "ARCHIVED", List.of("OWNER")),
            // Reapertura: el propietario puede volver a editar un proyecto aprobado o recuperar uno archivado.
            new ProjectTransition("APPROVED", "EDITING", List.of("OWNER")),
            new ProjectTransition("ARCHIVED", "APPROVED", List.of("OWNER")));

    public static List<ProjectTransition> projectTransitions() { return PROJECT_TRANSITIONS; }

    /**
     * Valida el cambio de estado del proyecto.
     * @param hasAvailableVersion el envío a revisión exige al menos una versión reproducible
     */
    public static void validProjectTransition(String current, String next, String role, boolean hasAvailableVersion) {
        ProjectTransition transition = PROJECT_TRANSITIONS.stream()
                .filter(t -> t.from().equals(current) && t.to().equals(next))
                .findFirst()
                .orElseThrow(() -> new RuleViolationException("Cambio de estado no permitido"));
        if (!transition.roles().contains(role))
            throw new ForbiddenException("Tu rol no puede realizar este cambio de estado");
        if ("IN_REVIEW".equals(next) && !hasAvailableVersion)
            throw new RuleViolationException("Sube al menos una versión antes de enviar a revisión");
    }

    /** Estado por defecto de las etiquetas mostradas en notificaciones. */
    public static final Map<String, String> PROJECT_STATE_LABELS = Map.of(
            "DRAFT", "Borrador", "EDITING", "En edición", "IN_REVIEW", "En revisión",
            "CHANGES_REQUESTED", "Cambios solicitados", "APPROVED", "Aprobado", "ARCHIVED", "Archivado");
}
