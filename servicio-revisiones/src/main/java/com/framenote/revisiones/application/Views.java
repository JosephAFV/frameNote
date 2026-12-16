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
}
