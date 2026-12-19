package com.framenote.common.internal;

import com.framenote.common.tx.TransactionEvents;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Envía los avisos al servicio de notificaciones (POST /internal/notifications y /internal/emails). */
@Component
public class HttpNotifier implements Notifier {
    private static final Logger log = LoggerFactory.getLogger(HttpNotifier.class);
    private final InternalClient client;
    private final TransactionEvents transactions;

    public HttpNotifier(InternalClient client, TransactionEvents transactions) {
        this.client = client;
        this.transactions = transactions;
    }

    @Override
    public void notify(Collection<String> recipientIds, String message) {
        notify(recipientIds, message, null);
    }

    @Override
    public void notify(Collection<String> recipientIds, String message, String link) {
        List<String> recipients = recipientIds.stream().distinct().toList();
        if (recipients.isEmpty()) return;
        Map<String, Object> payload = new HashMap<>();
        payload.put("recipientIds", recipients);
        payload.put("message", message);
        if (link != null) payload.put("link", link);
        transactions.afterCommit(() -> deliver("/internal/notifications", payload));
    }

    @Override
    public void email(String to, String subject, String body) {
        transactions.afterCommit(() -> deliver("/internal/emails", Map.of("to", to, "subject", subject, "body", body)));
    }

    private void deliver(String path, Map<String, Object> payload) {
        try {
            client.send("notificaciones", path, payload);
        } catch (RuntimeException error) {
            // Un aviso perdido no debe deshacer la operación principal, que ya se confirmó.
            log.warn("No se pudo entregar el aviso ({}): {}", path, error.getMessage());
        }
    }
}
