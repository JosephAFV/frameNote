package com.framenote.notificaciones.domain;

import java.time.Instant;

/** Aviso para una persona. El enlace lleva a la pantalla relacionada dentro de la aplicación. */
public class Notification {
    public String id = java.util.UUID.randomUUID().toString();
    public String recipientId;
    public String message;
    public String link;
    public boolean readFlag;
    public Instant createdAt = Instant.now();

    public Notification() {}

    /** Solo rutas internas de la app ("/projects/…"): nunca URLs externas ni esquemas como javascript:. */
    public static String safeLink(String link) {
        if (link == null || link.isBlank()) return null;
        return link.matches("^/[A-Za-z0-9/_-]{1,250}$") ? link : null;
    }
}
