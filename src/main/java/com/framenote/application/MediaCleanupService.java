package com.framenote.application;

import com.framenote.application.port.*;
import com.framenote.domain.*;
import java.io.IOException;
import java.util.List;

/** Elimina los archivos de versiones borradas y libera la cuota del espacio. */
public class MediaCleanupService {
    private final VideoVersionStore versions;
    private final VideoStore videos;
    private final ProjectStore projects;
    private final WorkspaceStore spaces;
    private final MediaStorage storage;

    public MediaCleanupService(VideoVersionStore versions, VideoStore videos, ProjectStore projects,
                               WorkspaceStore spaces, MediaStorage storage) {
        this.versions = versions;
        this.videos = videos;
        this.projects = projects;
        this.spaces = spaces;
        this.storage = storage;
    }

    public List<String> pendingPurges() {
        return versions.findByStatus("DELETED").stream()
                .filter(v -> !Boolean.TRUE.equals(v.storagePurged))
                .map(v -> v.id)
                .toList();
    }

    /** Se ejecuta en su propia transacción por versión: un fallo no bloquea a las demás. */
    public void purge(String versionId) throws IOException {
        VideoVersion candidate = versions.findById(versionId).orElseThrow(NotFoundException::new);
        Video video = videos.findById(candidate.videoId).orElseThrow(NotFoundException::new);
        Project project = projects.findById(video.projectId).orElseThrow(NotFoundException::new);
        Workspace space = spaces.lockById(project.workspaceId).orElseThrow(NotFoundException::new);
        if (Boolean.TRUE.equals(candidate.storagePurged)) return;
        if (candidate.storageKey != null) storage.delete(candidate.storageKey);
        space.usedBytes = Math.max(0, space.usedBytes - candidate.sizeBytes);
        candidate.storagePurged = true;
        spaces.save(space);
        versions.save(candidate);
    }
}
