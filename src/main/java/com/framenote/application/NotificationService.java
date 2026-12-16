package com.framenote.application;

import com.framenote.application.Views.NotificationView;
import com.framenote.application.port.NotificationStore;
import com.framenote.domain.ForbiddenException;
import com.framenote.domain.NotFoundException;
import com.framenote.domain.Notification;
import java.util.List;

public class NotificationService {
    private final NotificationStore notifications;

    public NotificationService(NotificationStore notifications) {
        this.notifications = notifications;
    }

    public void notify(String recipientId, String message) {
        Notification notification = new Notification();
        notification.recipientId = recipientId;
        notification.message = message;
        notifications.save(notification);
    }

    public List<NotificationView> list(String user) {
        return notifications.findTop100ByRecipientIdOrderByCreatedAtDesc(user).stream()
                .map(n -> new NotificationView(n.id, n.message, n.readFlag, n.createdAt))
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
