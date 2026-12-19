package com.framenote.revisiones.application.port;

import java.util.List;

/** Lo que revisiones necesita de videos (la versión) y de espacios (integrantes y auditoría). */
public interface ReviewContext {
    /** Versión con los permisos de la cuenta ya comprobados por videos y espacios. */
    VersionInfo version(String versionId, String accountId);

    /** Integrantes del proyecto, para notificar a propietarios y editores. */
    List<Member> members(String projectId, String accountId);

    void record(String projectId, String actorId, String action);

    /** Última versión disponible de cada video del proyecto. */
    List<LatestVersion> latestVersions(String projectId);

    record LatestVersion(String videoId, String videoTitle, String versionId, int version) {}

    record VersionInfo(String id, String videoId, String projectId, int version, long durationMs, String status,
                       boolean latest, boolean editable, String role) {
        public boolean hasRole(String... roles) {
            for (String allowed : roles) if (allowed.equals(role)) return true;
            return false;
        }
    }

    record Member(String accountId, String role) {}
}
