package com.framenote.videos.application;

import java.time.Instant;

/** Respuestas de los casos de uso. */
public final class Views {
    private Views() {}

    public record MediaLink(String url, Instant expiresAt) {}

    /** Lo que el servicio de revisiones necesita de una versión para validar observaciones. */
    public record VersionContext(String id, String videoId, String projectId, int version, long durationMs,
                                 String status, boolean latest, boolean editable, String role) {}
}
