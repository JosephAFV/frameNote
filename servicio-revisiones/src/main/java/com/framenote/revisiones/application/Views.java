package com.framenote.revisiones.application;

import java.time.Instant;

/** Respuestas de los casos de uso. */
public final class Views {
    private Views() {}

    public record AnnotationView(String id, String versionId, String authorId, String authorName, long timestampMs,
                                 Double x, Double y, String text, String geometryJson, String status,
                                 Instant createdAt) {}

    public record CommentView(String id, String annotationId, String authorId, String authorName, String text,
                              Instant createdAt) {}

    /** Observaciones de la última versión de un video, por estado. */
    public record VideoReview(String videoId, String videoTitle, String versionId, int version,
                              int open, int inProgress, int resolved) {
        public int total() { return open + inProgress + resolved; }
    }

    /**
     * Avance de la revisión de un proyecto: solo cuenta la última versión de cada video, que es la que
     * se aprueba. "open" agrupa pendientes y reabiertas.
     */
    public record ReviewSummary(int open, int inProgress, int resolved, int unresolved, int total, int progress,
                                java.util.List<VideoReview> videos) {
        /** progress: porcentaje resuelto (100 si no hay observaciones). */
        public static ReviewSummary of(int open, int inProgress, int resolved, java.util.List<VideoReview> videos) {
            int total = open + inProgress + resolved;
            int progress = total == 0 ? 100 : Math.round(resolved * 100f / total);
            return new ReviewSummary(open, inProgress, resolved, open + inProgress, total, progress, videos);
        }
    }
}
