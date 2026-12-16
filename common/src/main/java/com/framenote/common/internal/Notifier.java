package com.framenote.common.internal;

import java.util.Collection;

/**
 * Puerto para avisar a las personas. El adaptador entrega los avisos al servicio de notificaciones
 * solo cuando la transacción del caso de uso se confirma, para no notificar algo que se revirtió.
 */
public interface Notifier {
    /** Notificación dentro de la aplicación. */
    void notify(Collection<String> recipientIds, String message);

    default void notify(String recipientId, String message) {
        notify(java.util.List.of(recipientId), message);
    }

    /** Correo electrónico. */
    void email(String to, String subject, String body);
}
