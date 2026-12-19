package com.framenote.videos.application;

import com.framenote.common.domain.*;
import com.framenote.common.internal.Notifier;
import com.framenote.common.tx.TransactionEvents;
import com.framenote.videos.application.Views.MediaLink;
import com.framenote.videos.application.Views.VersionContext;
import com.framenote.videos.application.port.*;
import com.framenote.videos.application.port.MediaInspector.MediaInfo;
import com.framenote.videos.application.port.ProjectDirectory.ProjectContext;
import com.framenote.videos.domain.*;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Videos, publicación de versiones y enlaces temporales de reproducción.
 * Permisos, estado del proyecto y cuota los decide el servicio de espacios ({@link ProjectDirectory}).
 */
public class VideoService {
    private final ProjectDirectory projects;
    private final VideoStore videos;
    private final VideoVersionStore versions;
    private final MediaStorage storage;
    private final MediaInspector inspector;
    private final MediaUrlSigner signer;
    private final TransactionEvents transactions;
    private final Notifier notifier;
    private final ApplicationSettings settings;
    private final Clock clock;

    public VideoService(ProjectDirectory projects, VideoStore videos, VideoVersionStore versions, MediaStorage storage,
                        MediaInspector inspector, MediaUrlSigner signer, TransactionEvents transactions,
                        Notifier notifier, ApplicationSettings settings, Clock clock) {
        this.projects = projects;
        this.videos = videos;
        this.versions = versions;
        this.storage = storage;
        this.inspector = inspector;
        this.signer = signer;
        this.transactions = transactions;
        this.notifier = notifier;
        this.settings = settings;
        this.clock = clock;
    }

    public Video create(String projectId, String user, String title) {
        requireEditor(projects.context(projectId, user));
        Video video = new Video();
        video.projectId = projectId;
        video.title = Texts.validName(title, "Título");
        video.status = "ACTIVE";
        videos.save(video);
        projects.record(projectId, user, "VIDEO_CREATED:" + video.id);
        return video;
    }

    public List<Video> list(String projectId, String user) {
        projects.context(projectId, user);
        return videos.findByProjectId(projectId).stream().filter(v -> !"DELETED".equals(v.status)).toList();
    }

    public Video video(String id, String user) {
        Video video = activeVideo(id);
        projects.context(video.projectId, user);
        return video;
    }

    public VideoVersion version(String id, String user) {
        VideoVersion version = activeVersion(id);
        video(version.videoId, user);
        return version;
    }

    public List<VideoVersion> versions(String videoId, String user) {
        video(videoId, user);
        return history(videoId);
    }

    /** Datos de una versión para el servicio de revisiones, con permisos ya comprobados. */
    public VersionContext versionContext(String versionId, String user) {
        VideoVersion version = activeVersion(versionId);
        Video video = activeVideo(version.videoId);
        ProjectContext project = projects.context(video.projectId, user);
        List<VideoVersion> history = history(video.id);
        boolean latest = !history.isEmpty() && history.getFirst().id.equals(version.id);
        return new VersionContext(version.id, video.id, video.projectId, version.version, version.durationMs,
                version.status, latest, project.editable(), project.role());
    }

    /** Última versión disponible de cada video activo del proyecto (para el resumen de revisión). */
    public List<Views.LatestVersion> latestVersions(String projectId) {
        List<Views.LatestVersion> result = new java.util.ArrayList<>();
        for (Video video : videos.findByProjectId(projectId)) {
            if ("DELETED".equals(video.status)) continue;
            history(video.id).stream().filter(v -> "AVAILABLE".equals(v.status)).findFirst()
                    .ifPresent(v -> result.add(new Views.LatestVersion(video.id, video.title, v.id, v.version)));
        }
        return result;
    }

    public boolean hasAvailableVersion(String projectId) {
        return versions.existsAvailableInProject(projectId);
    }

    /**
     * Publica una versión nueva. La duración se lee del archivo en el servidor; la enviada por el navegador solo
     * se usa si el contenedor no la declara. La cuota se reserva en el servicio de espacios antes de guardar el
     * archivo; si algo falla después, se devuelve (compensación).
     */
    public VideoVersion upload(String videoId, String user, Long clientDurationMs, MediaContent file) {
        return upload(videoId, user, clientDurationMs, file, null);
    }

    /** @param changeNotes qué cambió respecto a la versión anterior (opcional, se muestra a los revisores) */
    public VideoVersion upload(String videoId, String user, Long clientDurationMs, MediaContent file, String changeNotes) {
        Video video = video(videoId, user);
        ProjectContext project = projects.context(video.projectId, user);
        requireEditor(project);
        String notes = VideoVersion.validChangeNotes(changeNotes);
        if (file == null || file.size() <= 0) throw new RuleViolationException("Selecciona un archivo MP4");

        MediaInfo info = inspector.inspect(file);
        if (!info.validContainer()) throw new RuleViolationException("Solo se aceptan archivos MP4 válidos");
        long durationMs;
        if (info.durationMs() != null && info.durationMs() > 0) durationMs = info.durationMs();
        else if (clientDurationMs != null && clientDurationMs > 0) durationMs = clientDurationMs;
        else throw new RuleViolationException("No se pudo determinar la duración del video");

        long size = file.size();
        projects.reserveStorage(video.projectId, user, size);
        String key = UUID.randomUUID() + ".mp4";
        // Si la transacción local falla, se borra el archivo y se devuelve la cuota reservada.
        transactions.afterRollback(() -> {
            try { storage.delete(key); } catch (IOException ignored) { }
            projects.releaseStorage(video.projectId, size);
        });
        try {
            storage.save(key, file);
        } catch (IOException error) {
            throw new RuleViolationException("No se pudo guardar el video. Intenta de nuevo.");
        }

        int number = versions.findByVideoIdOrderByVersionDesc(videoId).stream()
                .mapToInt(v -> v.version).max().orElse(0) + 1;
        VideoVersion version = new VideoVersion();
        version.videoId = videoId;
        version.version = number;
        version.durationMs = durationMs;
        version.sizeBytes = size;
        version.status = "AVAILABLE";
        version.storageKey = key;
        version.changeNotes = notes;
        versions.save(version);
        projects.record(video.projectId, user, "VERSION_UPLOADED:" + version.id + ":v" + number);
        // Los revisores necesitan saber que hay algo nuevo que revisar.
        List<String> team = project.members().stream()
                .map(ProjectDirectory.MemberRole::accountId)
                .filter(id -> !id.equals(user))
                .toList();
        notifier.notify(team, "Nueva versión " + number + " de «" + video.title + "» lista para revisar"
                + (notes == null ? "" : ": " + (notes.length() > 120 ? notes.substring(0, 117) + "…" : notes)),
                "/versions/" + version.id);
        return version;
    }

    /** Enlace firmado y temporal que el reproductor usa como src; admite peticiones por rangos. */
    public MediaLink streamLink(String versionId, String user) {
        VideoVersion version = version(versionId, user);
        if (!"AVAILABLE".equals(version.status)) throw new RuleViolationException("Video no disponible");
        Instant expires = clock.instant().plus(settings.mediaLinkTtl());
        String url = "/api/media/" + version.id + "?exp=" + expires.getEpochSecond()
                + "&sig=" + signer.signature(version.id, expires);
        return new MediaLink(url, expires);
    }

    /** Devuelve la clave de almacenamiento si la firma es válida y no venció. */
    public String resolveSignedMedia(String versionId, long expiresAtEpochSeconds, String signature) {
        if (expiresAtEpochSeconds < clock.instant().getEpochSecond()
                || !signer.verify(versionId, expiresAtEpochSeconds, signature))
            throw new ForbiddenException("Enlace de video vencido o inválido");
        VideoVersion version = versions.findById(versionId).orElseThrow(NotFoundException::new);
        if (!"AVAILABLE".equals(version.status)) throw new NotFoundException();
        return version.storageKey;
    }

    // ---- Borrado lógico: los archivos se eliminan después en segundo plano ----

    public void deleteVideo(String id, String actor) {
        Video video = activeVideo(id);
        requireEditor(projects.context(video.projectId, actor));
        removeVideo(video);
        projects.record(video.projectId, actor, "VIDEO_DELETED:" + id);
    }

    public void deleteVersion(String id, String actor) {
        VideoVersion version = activeVersion(id);
        Video video = videos.findById(version.videoId).orElseThrow(NotFoundException::new);
        requireEditor(projects.context(video.projectId, actor));
        version.status = "DELETED";
        versions.save(version);
        projects.record(video.projectId, actor, "VERSION_DELETED:" + id);
    }

    /** Lo pide el servicio de espacios al borrar un proyecto (ya comprobó que lo pide el propietario). */
    public int removeProjectContent(String projectId) {
        int count = 0;
        for (Video video : videos.findByProjectId(projectId)) {
            if ("DELETED".equals(video.status)) continue;
            removeVideo(video);
            count++;
        }
        return count;
    }

    private void removeVideo(Video video) {
        for (VideoVersion version : versions.findByVideoIdOrderByVersionDesc(video.id)) {
            version.status = "DELETED";
            versions.save(version);
        }
        video.status = "DELETED";
        videos.save(video);
    }

    private static void requireEditor(ProjectContext project) {
        if (!project.hasRole("OWNER", "EDITOR")) throw new ForbiddenException("No tienes permiso para esta acción");
        if (!project.editable()) throw new RuleViolationException("El proyecto no admite cambios en su estado actual");
    }

    private Video activeVideo(String id) {
        Video video = videos.findById(id).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(video.status)) throw new NotFoundException();
        return video;
    }

    private VideoVersion activeVersion(String id) {
        VideoVersion version = versions.findById(id).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(version.status)) throw new NotFoundException();
        return version;
    }

    private List<VideoVersion> history(String videoId) {
        return versions.findByVideoIdOrderByVersionDesc(videoId).stream()
                .filter(v -> !"DELETED".equals(v.status))
                .toList();
    }
}
