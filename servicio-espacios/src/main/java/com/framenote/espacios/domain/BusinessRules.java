package com.framenote.espacios.domain;

import com.framenote.common.domain.*;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reglas de espacios y proyectos: cuota, tamaño de archivo, edición y flujo de estados. */
public final class BusinessRules {

    public static final Set<String> COLLABORATOR_ROLES = Set.of("EDITOR", "REVIEWER");

    private BusinessRules() {}

    public static String validName(String value, String field) {
        return Texts.validName(value, field);
    }

    public static String normalizeEmail(String email) {
        return Texts.normalizeEmail(email);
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






    /** Solo se aprueba cuando no quedan observaciones abiertas en la última versión de cada video. */
    public static void validApproval(int unresolvedNotes) {
        if (unresolvedNotes > 0)
            throw new RuleViolationException("No se puede aprobar: queda" + (unresolvedNotes == 1 ? "" : "n") + " "
                    + unresolvedNotes + (unresolvedNotes == 1 ? " observación" : " observaciones")
                    + " sin resolver en la última versión. Resuélvelas o solicita cambios.");
    }

    public static boolean isEditable(String state) {
        return !"APPROVED".equals(state) && !"ARCHIVED".equals(state);
    }

    public static void requireEditable(String state) {
        if (!isEditable(state)) throw new RuleViolationException("Proyecto no editable: está aprobado o archivado");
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
