package com.framenote.application;

import com.framenote.application.Views.MediaLink;
import com.framenote.application.port.*;
import com.framenote.application.port.MediaInspector.MediaInfo;
import com.framenote.domain.*;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Videos, publicación de versiones y enlaces temporales de reproducción. */
public class VideoService {
    private final WorkspaceService permissions;
    private final VideoStore videos;
    private final VideoVersionStore versions;
    private final WorkspaceStore workspaces;
    private final AuditLogStore audit;
    private final MediaStorage storage;
    private final MediaInspector inspector;
    private final MediaUrlSigner signer;
    private final TransactionEvents transactions;
    private final ApplicationSettings settings;
    private final Clock clock;

    public VideoService(WorkspaceService permissions, VideoStore videos, VideoVersionStore versions,
                        WorkspaceStore workspaces, AuditLogStore audit, MediaStorage storage,
                        MediaInspector inspector, MediaUrlSigner signer, TransactionEvents transactions,
                        ApplicationSettings settings, Clock clock) {
        this.permissions = permissions;
        this.videos = videos;
        this.versions = versions;
        this.workspaces = workspaces;
        this.audit = audit;
        this.storage = storage;
        this.inspector = inspector;
        this.signer = signer;
        this.transactions = transactions;
        this.settings = settings;
        this.clock = clock;
    }

    public Video create(String projectId, String user, String title) {
        permissions.allowProject(projectId, user, "OWNER", "EDITOR");
        BusinessRules.requireEditable(permissions.lockProject(projectId, user).status);
        Video video = new Video();
        video.projectId = projectId;
        video.title = BusinessRules.validName(title, "Título");
        video.status = "ACTIVE";
        videos.save(video);
        record(projectId, user, "VIDEO_CREATED:" + video.id);
        return video;
    }

    public List<Video> list(String projectId, String user) {
        permissions.project(projectId, user);
        return videos.findByProjectId(projectId).stream().filter(v -> !"DELETED".equals(v.status)).toList();
    }

    public Video video(String id, String user) {
        Video video = videos.findById(id).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(video.status)) throw new NotFoundException();
        permissions.project(video.projectId, user);
        return video;
    }

    public VideoVersion version(String id, String user) {
        VideoVersion version = versions.findById(id).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(version.status)) throw new NotFoundException();
        video(version.videoId, user);
        return version;
    }

    public List<VideoVersion> versions(String videoId, String user) {
        video(videoId, user);
        return versions.findByVideoIdOrderByVersionDesc(videoId).stream()
                .filter(v -> !"DELETED".equals(v.status))
                .toList();
    }

    /** Las observaciones solo se escriben sobre la versión más reciente de un proyecto editable. */
    public void requireCurrentVersion(VideoVersion version, String actor) {
        Video video = video(version.videoId, actor);
        BusinessRules.requireEditable(permissions.lockProject(video.projectId, actor).status);
        List<VideoVersion> history = versions(video.id, actor);
        if (history.isEmpty() || !history.getFirst().id.equals(version.id))
            throw new RuleViolationException("La versión anterior es de solo lectura");
    }

    /**
     * Publica una versión nueva. La duración se lee del archivo en el servidor; la enviada por el
     * navegador solo se usa si el contenedor no la declara.
     */
    public VideoVersion upload(String videoId, String user, Long clientDurationMs, MediaContent file) {
        Video video = video(videoId, user);
        permissions.allowProject(video.projectId, user, "OWNER", "EDITOR");
        if (file == null || file.size() <= 0) throw new RuleViolationException("Selecciona un archivo MP4");
        Project project = permissions.lockProject(video.projectId, user);
        BusinessRules.requireEditable(project.status);
        Workspace workspace = workspaces.lockById(project.workspaceId).orElseThrow(NotFoundException::new);
        BusinessRules.validFileSize(file.size(), workspace.currentPlan());
        BusinessRules.validQuota(workspace.usedBytes, workspace.reservedBytes, file.size(), workspace.maxBytes);

        MediaInfo info = inspector.inspect(file);
        if (!info.validContainer()) throw new RuleViolationException("Solo se aceptan archivos MP4 válidos");
        long durationMs;
        if (info.durationMs() != null && info.durationMs() > 0) durationMs = info.durationMs();
        else if (clientDurationMs != null && clientDurationMs > 0) durationMs = clientDurationMs;
        else throw new RuleViolationException("No se pudo determinar la duración del video");

        int number = versions.findByVideoIdOrderByVersionDesc(videoId).stream()
                .mapToInt(v -> v.version).max().orElse(0) + 1;
        String key = UUID.randomUUID() + ".mp4";
        try {
            storage.save(key, file);
        } catch (IOException error) {
            throw new RuleViolationException("No se pudo guardar el video. Intenta de nuevo.");
        }
        // Si la transacción falla después de escribir el archivo, se borra para no dejar huérfanos.
        transactions.afterRollback(() -> {
            try { storage.delete(key); } catch (IOException ignored) { }
        });

        VideoVersion version = new VideoVersion();
        version.videoId = videoId;
        version.version = number;
        version.durationMs = durationMs;
        version.sizeBytes = file.size();
        version.status = "AVAILABLE";
        version.storageKey = key;
        versions.save(version);
        workspace.usedBytes += file.size();
        workspaces.save(workspace);
        record(video.projectId, user, "VERSION_UPLOADED:" + version.id + ":v" + number);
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

    private void record(String projectId, String actor, String action) {
        AuditLog log = new AuditLog();
        log.projectId = projectId;
        log.actorId = actor;
        log.action = action;
        audit.save(log);
    }
}
