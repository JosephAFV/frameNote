package com.framenote.espacios.application;

import com.framenote.common.internal.AccountDirectory;
import com.framenote.espacios.application.Views.AuditEntry;
import com.framenote.espacios.application.port.AuditLogStore;
import com.framenote.espacios.domain.AuditLog;
import java.util.List;
import java.util.Map;

/** Historial de acciones de cada proyecto. Los demás servicios registran aquí lo que hacen. */
public class AuditService {
    private final WorkspaceService access;
    private final AuditLogStore logs;
    private final AccountDirectory directory;

    public AuditService(WorkspaceService access, AuditLogStore logs, AccountDirectory directory) {
        this.access = access;
        this.logs = logs;
        this.directory = directory;
    }

    public void record(String projectId, String actor, String action) {
        AuditLog log = new AuditLog();
        log.projectId = projectId;
        log.actorId = actor;
        log.action = action == null ? "" : action.length() > 1000 ? action.substring(0, 1000) : action;
        logs.save(log);
    }

    public List<AuditEntry> list(String projectId, String actor) {
        access.allowProject(projectId, actor, "OWNER");
        var entries = logs.findByProjectIdOrderByCreatedAtDesc(projectId);
        Map<String, String> names = directory.names(entries.stream().map(e -> e.actorId).toList());
        return entries.stream()
                .map(e -> new AuditEntry(e.id, e.actorId, names.getOrDefault(e.actorId, "Cuenta"), e.action, e.createdAt))
                .toList();
    }
}
