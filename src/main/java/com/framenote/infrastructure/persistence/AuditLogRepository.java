package com.framenote.infrastructure.persistence;

import com.framenote.application.port.AuditLogStore;
import com.framenote.domain.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto AuditLogStore. */
public interface AuditLogRepository extends JpaRepository<AuditLog, String>, AuditLogStore {
    java.util.List<AuditLog> findByProjectIdOrderByCreatedAtDesc(String projectId);
}
