package com.framenote.application;

import com.framenote.application.port.*;
import com.framenote.domain.*;

/** Borrado lógico de proyectos, videos y versiones. Los archivos se eliminan después en segundo plano. */
public class ContentDeletionService {
    private final WorkspaceService access;
    private final ProjectStore projects;
    private final VideoStore videos;
    private final VideoVersionStore versions;
    private final AuditLogStore audit;

    public ContentDeletionService(WorkspaceService access, ProjectStore projects, VideoStore videos,
                                  VideoVersionStore versions, AuditLogStore audit) {
        this.access = access;
        this.projects = projects;
        this.videos = videos;
        this.versions = versions;
        this.audit = audit;
    }

    public void deleteProject(String id, String actor) {
        Project project = authorize(id, actor, "OWNER");
        for (Video video : videos.findByProjectId(id)) removeVideo(video);
        project.status = "DELETED";
        projects.save(project);
        record(id, actor, "PROJECT_DELETED:" + id);
    }

    public void deleteVideo(String id, String actor) {
        Video video = videos.findById(id).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(video.status)) throw new NotFoundException();
        authorize(video.projectId, actor, "OWNER", "EDITOR");
        removeVideo(video);
        record(video.projectId, actor, "VIDEO_DELETED:" + id);
    }

    public void deleteVersion(String id, String actor) {
        VideoVersion version = versions.findById(id).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(version.status)) throw new NotFoundException();
        Video video = videos.findById(version.videoId).orElseThrow(NotFoundException::new);
        authorize(video.projectId, actor, "OWNER", "EDITOR");
        version.status = "DELETED";
        versions.save(version);
        record(video.projectId, actor, "VERSION_DELETED:" + id);
    }

    private Project authorize(String projectId, String actor, String... roles) {
        access.allowProject(projectId, actor, roles);
        Project project = access.lockProject(projectId, actor);
        BusinessRules.requireEditable(project.status);
        return project;
    }

    private void removeVideo(Video video) {
        for (VideoVersion version : versions.findByVideoIdOrderByVersionDesc(video.id)) {
            version.status = "DELETED";
            versions.save(version);
        }
        video.status = "DELETED";
        videos.save(video);
    }

    private void record(String projectId, String actor, String action) {
        AuditLog log = new AuditLog();
        log.projectId = projectId;
        log.actorId = actor;
        log.action = action;
        audit.save(log);
    }
}
