package com.framenote.notificaciones.application;

import com.framenote.notificaciones.application.Views.NotificationView;
import com.framenote.notificaciones.application.port.NotificationStore;
import com.framenote.common.domain.ForbiddenException;
import com.framenote.common.domain.NotFoundException;
import com.framenote.common.domain.RuleViolationException;
import com.framenote.notificaciones.domain.Notification;
import java.util.List;

/** Avisos dentro de la aplicación. Los demás servicios los crean; cada persona lee y marca los suyos. */
public class NotificationService {
    private final NotificationStore notifications;

    public NotificationService(NotificationStore notifications) {
        this.notifications = notifications;
    }

    public void notify(String recipientId, String message) {
        notify(recipientId, message, null);
    }

    public void notify(String recipientId, String message, String link) {
        Notification notification = new Notification();
        notification.recipientId = recipientId;
        notification.message = message;
        notification.link = Notification.safeLink(link);
        notifications.save(notification);
    }

    /** Un mismo aviso para varias personas (lo usan los demás servicios). */
    public int deliver(List<String> recipientIds, String message) {
        return deliver(recipientIds, message, null);
    }

    /** Un mismo aviso, con enlace opcional a la pantalla relacionada. */
    public int deliver(List<String> recipientIds, String message, String link) {
        if (message == null || message.isBlank()) throw new RuleViolationException("Mensaje vacío");
        String text = message.length() > 1000 ? message.substring(0, 999) + "…" : message;
        List<String> recipients = recipientIds == null ? List.of() : recipientIds.stream()
                .filter(id -> id != null && !id.isBlank()).distinct().toList();
        recipients.forEach(id -> notify(id, text, link));
        return recipients.size();
    }

    public List<NotificationView> list(String user) {
        return notifications.findTop100ByRecipientIdOrderByCreatedAtDesc(user).stream()
                .map(n -> new NotificationView(n.id, n.message, n.link, n.readFlag, n.createdAt))
                .toList();
    }

    public long unreadCount(String user) {
        return notifications.countByRecipientIdAndReadFlagFalse(user);
    }

    public void markRead(String id, String user) {
        Notification notification = notifications.findById(id).orElseThrow(NotFoundException::new);
        if (!notification.recipientId.equals(user)) throw new ForbiddenException("No es tu notificación");
        notification.readFlag = true;
        notifications.save(notification);
    }

    public void markAllRead(String user) {
        for (Notification notification : notifications.findByRecipientIdAndReadFlagFalse(user)) {
            notification.readFlag = true;
            notifications.save(notification);
        }
    }
}
