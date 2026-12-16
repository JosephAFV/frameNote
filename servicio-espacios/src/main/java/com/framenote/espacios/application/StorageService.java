package com.framenote.espacios.application;

import com.framenote.common.domain.NotFoundException;
import com.framenote.espacios.application.port.ProjectStore;
import com.framenote.espacios.application.port.WorkspaceStore;
import com.framenote.espacios.domain.*;

/**
 * Cuota de almacenamiento del espacio. El servicio de videos la reserva antes de guardar un archivo y la
 * libera cuando lo elimina. El bloqueo del espacio serializa las decisiones de cuota.
 */
public class StorageService {
    private final WorkspaceService access;
    private final WorkspaceStore workspaces;
    private final ProjectStore projects;

    public StorageService(WorkspaceService access, WorkspaceStore workspaces, ProjectStore projects) {
        this.access = access;
        this.workspaces = workspaces;
        this.projects = projects;
    }

    /** Comprueba el tamaño máximo del plan y la cuota libre, y suma los bytes al espacio del proyecto. */
    public void reserve(String projectId, String accountId, long bytes) {
        access.allowProject(projectId, accountId, "OWNER", "EDITOR");
        Project project = access.lockProject(projectId, accountId);
        BusinessRules.requireEditable(project.status);
        Workspace workspace = workspaces.lockById(project.workspaceId).orElseThrow(NotFoundException::new);
        BusinessRules.validFileSize(bytes, workspace.currentPlan());
        BusinessRules.validQuota(workspace.usedBytes, workspace.reservedBytes, bytes, workspace.maxBytes);
        workspace.usedBytes += bytes;
        workspaces.save(workspace);
    }

    /** Devuelve bytes al espacio (archivo eliminado o subida fallida). Nunca deja el uso en negativo. */
    public void release(String projectId, long bytes) {
        if (bytes <= 0) return;
        Project project = projects.findById(projectId).orElseThrow(NotFoundException::new);
        Workspace workspace = workspaces.lockById(project.workspaceId).orElseThrow(NotFoundException::new);
        workspace.usedBytes = Math.max(0, workspace.usedBytes - bytes);
        workspaces.save(workspace);
    }
}
