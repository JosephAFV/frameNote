package com.framenote.espacios.application.port;

import com.framenote.espacios.domain.AuditLog;

public interface AuditLogStore {
    java.util.Optional<AuditLog> findById(String id);
    <S extends AuditLog> S save(S entity);
    java.util.List<AuditLog> findByProjectIdOrderByCreatedAtDesc(String projectId);
}
