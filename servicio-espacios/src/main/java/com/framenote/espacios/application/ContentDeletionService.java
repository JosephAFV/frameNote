package com.framenote.espacios.application;

import com.framenote.espacios.application.port.*;
import com.framenote.espacios.domain.*;

/**
 * Borrado lógico de proyectos. Los videos del proyecto los borra el servicio de videos; sus archivos se
 * eliminan después en segundo plano y la cuota se libera cuando ese servicio lo informa.
 */
public class ContentDeletionService {
    private final WorkspaceService access;
    private final ProjectStore projects;
    private final VideoCatalog videos;
    private final AuditService audit;

    public ContentDeletionService(WorkspaceService access, ProjectStore projects, VideoCatalog videos, AuditService audit) {
        this.access = access;
        this.projects = projects;
        this.videos = videos;
        this.audit = audit;
    }

    public void deleteProject(String id, String actor) {
        access.allowProject(id, actor, "OWNER");
        Project project = access.lockProject(id, actor);
        BusinessRules.requireEditable(project.status);
        // Primero el contenido: si el servicio de videos falla, el proyecto no queda borrado a medias.
        videos.removeProjectContent(id);
        project.status = "DELETED";
        projects.save(project);
        audit.record(id, actor, "PROJECT_DELETED:" + id);
    }
}
