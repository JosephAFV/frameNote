package com.framenote.videos.application;

import com.framenote.common.domain.NotFoundException;
import com.framenote.videos.application.port.*;
import com.framenote.videos.domain.*;
import java.io.IOException;
import java.util.List;

/** Elimina los archivos de versiones borradas y pide al servicio de espacios liberar su cuota. */
public class MediaCleanupService {
    private final VideoVersionStore versions;
    private final VideoStore videos;
    private final ProjectDirectory projects;
    private final MediaStorage storage;

    public MediaCleanupService(VideoVersionStore versions, VideoStore videos, ProjectDirectory projects,
                               MediaStorage storage) {
        this.versions = versions;
        this.videos = videos;
        this.projects = projects;
        this.storage = storage;
    }

    public List<String> pendingPurges() {
        return versions.findByStatus("DELETED").stream()
                .filter(v -> !Boolean.TRUE.equals(v.storagePurged))
                .map(v -> v.id)
                .toList();
    }

    /**
     * Se ejecuta en su propia transacción por versión: un fallo no bloquea a las demás. La cuota se libera
     * antes de marcar la versión como purgada; si espacios no responde, se reintenta en la siguiente pasada.
     */
    public void purge(String versionId) throws IOException {
        VideoVersion candidate = versions.findById(versionId).orElseThrow(NotFoundException::new);
        if (Boolean.TRUE.equals(candidate.storagePurged)) return;
        Video video = videos.findById(candidate.videoId).orElseThrow(NotFoundException::new);
        if (candidate.storageKey != null) storage.delete(candidate.storageKey);
        projects.releaseStorage(video.projectId, candidate.sizeBytes);
        candidate.storagePurged = true;
        versions.save(candidate);
    }
}
