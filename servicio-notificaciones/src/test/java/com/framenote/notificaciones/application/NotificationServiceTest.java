package com.framenote.notificaciones.application;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.common.domain.ForbiddenException;
import com.framenote.common.domain.RuleViolationException;
import com.framenote.notificaciones.application.port.NotificationStore;
import com.framenote.notificaciones.domain.Notification;
import java.util.*;
import org.junit.jupiter.api.Test;

class NotificationServiceTest {
    private final Map<String, Notification> rows = new LinkedHashMap<>();
    private final NotificationStore store = new NotificationStore() {
        public Optional<Notification> findById(String id) { return Optional.ofNullable(rows.get(id)); }
        public List<Notification> findTop100ByRecipientIdOrderByCreatedAtDesc(String r) {
            return rows.values().stream().filter(n -> r.equals(n.recipientId)).toList();
        }
        public List<Notification> findByRecipientIdAndReadFlagFalse(String r) {
            return rows.values().stream().filter(n -> r.equals(n.recipientId) && !n.readFlag).toList();
        }
        public long countByRecipientIdAndReadFlagFalse(String r) { return findByRecipientIdAndReadFlagFalse(r).size(); }
        public <S extends Notification> S save(S n) { rows.put(n.id, n); return n; }
    };
    private final NotificationService service = new NotificationService(store);

    @Test
    void deliversOncePerRecipient() {
        assertEquals(2, service.deliver(Arrays.asList("ana", "luis", "ana", null), "Hola"));
        assertEquals(1, service.unreadCount("ana"));
        assertThrows(RuleViolationException.class, () -> service.deliver(List.of("ana"), " "));
    }

    @Test
    void onlyTheRecipientMarksAsRead() {
        service.deliver(List.of("ana"), "Hola");
        String id = service.list("ana").getFirst().id();
        assertThrows(ForbiddenException.class, () -> service.markRead(id, "luis"));
        service.markRead(id, "ana");
        assertEquals(0, service.unreadCount("ana"));
    }

    @Test
    void mailRejectsInvalidAddress() {
        List<String> sent = new ArrayList<>();
        MailService mail = new MailService((to, subject, body) -> sent.add(to));
        assertThrows(RuleViolationException.class, () -> mail.send("no-es-correo", "Asunto", "Cuerpo"));
        mail.send("Ana@Example.com", "Asunto", "Cuerpo");
        assertEquals(List.of("ana@example.com"), sent);
    }

    @Test
    void onlyInternalLinksAreKept() {
        service.deliver(List.of("ana"), "Nueva versión", "/versions/abc-123");
        service.deliver(List.of("ana"), "Phishing", "javascript:alert(1)");
        service.deliver(List.of("ana"), "Externo", "https://malo.example/x");
        List<String> links = service.list("ana").stream().map(v -> String.valueOf(v.link())).toList();
        assertTrue(links.contains("/versions/abc-123"));
        assertEquals(2, links.stream().filter("null"::equals).count());
    }
}
