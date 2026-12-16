package com.framenote.notificaciones.infrastructure.persistence;

import com.framenote.notificaciones.application.port.NotificationStore;
import com.framenote.notificaciones.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto NotificationStore. */
public interface NotificationRepository extends JpaRepository<Notification, String>, NotificationStore {
    java.util.List<Notification> findTop100ByRecipientIdOrderByCreatedAtDesc(String recipientId);
    java.util.List<Notification> findByRecipientIdAndReadFlagFalse(String recipientId);
    long countByRecipientIdAndReadFlagFalse(String recipientId);
}
