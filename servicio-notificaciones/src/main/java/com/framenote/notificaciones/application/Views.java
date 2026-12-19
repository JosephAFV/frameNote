package com.framenote.notificaciones.application;

import java.time.Instant;

/** Respuestas de los casos de uso. */
public final class Views {
    private Views() {}

    public record NotificationView(String id, String message, String link, boolean read, Instant createdAt) {}
}
