package com.framenote.common.internal;

import java.util.Collection;
import java.util.List;

/**
 * Puerto para avisar a las personas. El adaptador entrega los avisos al servicio de notificaciones
 * solo cuando la transacción del caso de uso se confirma, para no notificar algo que se revirtió.
 */
public interface Notifier {
    /** Notificación dentro de la aplicación. */
    void notify(Collection<String> recipientIds, String message);

    /**
     * Notificación con enlace a la pantalla relacionada (ruta interna de la app, p. ej. "/versions/{id}").
     * Los adaptadores que no manejan enlaces envían solo el mensaje.
     */
    default void notify(Collection<String> recipientIds, String message, String link) {
        notify(recipientIds, message);
    }

    default void notify(String recipientId, String message) {
        notify(List.of(recipientId), message);
    }

    default void notify(String recipientId, String message, String link) {
        notify(List.of(recipientId), message, link);
    }

    /** Correo electrónico. */
    void email(String to, String subject, String body);
}
