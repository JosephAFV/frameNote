package com.framenote.videos.application.port;

import java.util.List;

/** Lo que el servicio de videos necesita del servicio de espacios: permisos, cuota y auditoría. */
public interface ProjectDirectory {
    /** Permisos de la cuenta sobre el proyecto. Lanza 403/404 si no tiene acceso. */
    ProjectContext context(String projectId, String accountId);

    /** Reserva cuota para un archivo nuevo; valida tamaño máximo del plan, cuota y que el proyecto sea editable. */
    void reserveStorage(String projectId, String accountId, long bytes);

    /** Devuelve cuota al espacio del proyecto. */
    void releaseStorage(String projectId, long bytes);

    void record(String projectId, String actorId, String action);

    record MemberRole(String accountId, String role) {}

    record ProjectContext(String projectId, String workspaceId, String name, String status, boolean editable,
                          String role, List<MemberRole> members) {
        public boolean hasRole(String... roles) {
            for (String allowed : roles) if (allowed.equals(role)) return true;
            return false;
        }
    }
}
