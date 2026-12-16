package com.framenote.notificaciones.application.port;

import com.framenote.notificaciones.domain.Notification;
import java.util.List;
import java.util.Optional;

public interface NotificationStore {
    Optional<Notification> findById(String id);
    List<Notification> findTop100ByRecipientIdOrderByCreatedAtDesc(String recipientId);
    List<Notification> findByRecipientIdAndReadFlagFalse(String recipientId);
    long countByRecipientIdAndReadFlagFalse(String recipientId);
    <S extends Notification> S save(S entity);
}
