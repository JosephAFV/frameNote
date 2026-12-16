package com.framenote.infrastructure.persistence;

import com.framenote.application.port.NotificationStore;
import com.framenote.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto NotificationStore. */
public interface NotificationRepository extends JpaRepository<Notification, String>, NotificationStore {
    java.util.List<Notification> findTop100ByRecipientIdOrderByCreatedAtDesc(String recipientId);
    java.util.List<Notification> findByRecipientIdAndReadFlagFalse(String recipientId);
    long countByRecipientIdAndReadFlagFalse(String recipientId);
}
