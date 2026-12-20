package com.framenote.videos.application;

import java.time.Instant;

/** Respuestas de los casos de uso. */
public final class Views {
    private Views() {}

    public record MediaLink(String url, Instant expiresAt, String mimeType, String originalFormat) {
        public MediaLink(String url, Instant expiresAt) {
            this(url, expiresAt, "video/mp4", "MP4");
        }
    }

    public record ResolvedMedia(String storageKey, String mimeType) {}

    public record SupportedFormatView(String code, String extension, String mimeType, boolean browserNative,
                                      String description) {}

    /** Lo que el servicio de revisiones necesita de una versión para validar observaciones. */
    public record VersionContext(String id, String videoId, String projectId, int version, long durationMs,
                                 String status, boolean latest, boolean editable, String role) {}

    /** Metadatos completos de un video y su versión para el microservicio asistente de IA. */
    public record VersionTechnicalMetadata(String versionId, String videoId, String projectId, String videoTitle,
                                           int version, long durationMs, long sizeBytes, String originalFormat,
                                           String mimeType, String videoCodec, Integer width, Integer height,
                                           String changeNotes) {}

    /** Última versión disponible de un video. */
    public record LatestVersion(String videoId, String videoTitle, String versionId, int version) {}
}
