package com.framenote.application;

import com.framenote.application.Views.*;
import com.framenote.application.port.*;
import com.framenote.domain.*;
import java.util.List;
import java.util.Map;

/** Observaciones sobre un instante de la versión, conversación y seguimiento. */
public class FeedbackService {
    private final WorkspaceService auth;
    private final VideoService videos;
    private final AnnotationStore annotations;
    private final CommentStore comments;
    private final VideoStore videoStore;
    private final AuditLogStore logs;
    private final NotificationService notifications;
    private final AccountService directory;
    private final GeometryPolicy geometry;

    public FeedbackService(WorkspaceService auth, VideoService videos, AnnotationStore annotations,
                           CommentStore comments, VideoStore videoStore, AuditLogStore logs,
                           NotificationService notifications, AccountService directory, GeometryPolicy geometry) {
        this.auth = auth;
        this.videos = videos;
        this.annotations = annotations;
        this.comments = comments;
        this.videoStore = videoStore;
        this.logs = logs;
        this.notifications = notifications;
        this.directory = directory;
        this.geometry = geometry;
    }

    public AnnotationView annotate(String versionId, String actor, long timestampMs, Double x, Double y,
                                   String text, String geometryJson) {
        VideoVersion version = videos.version(versionId, actor);
        String projectId = projectOf(version);
        auth.allowProject(projectId, actor, "OWNER", "EDITOR", "REVIEWER");
        videos.requireCurrentVersion(version, actor);
        if (!"AVAILABLE".equals(version.status)) throw new RuleViolationException("Versión no disponible");
        BusinessRules.validTimestamp(timestampMs, version.durationMs);
        BusinessRules.validCoordinates(x, y);
        boolean hasText = text != null && !text.isBlank();
        boolean hasDrawing = geometryJson != null && !geometryJson.isBlank();
        if (!hasText && !hasDrawing) throw new RuleViolationException("Incluye texto o un dibujo");
        if (hasText && text.length() > BusinessRules.MAX_TEXT_LENGTH)
            throw new RuleViolationException("El comentario es demasiado largo");
        if (hasDrawing) geometry.validate(geometryJson);

        Annotation annotation = new Annotation();
        annotation.versionId = versionId;
        annotation.authorId = actor;
        annotation.timestampMs = timestampMs;
        annotation.x = x;
        annotation.y = y;
        annotation.text = hasText ? text.strip() : null;
        annotation.geometryJson = hasDrawing ? geometryJson : null;
        annotation.status = "PENDING";
        annotations.save(annotation);

        String author = directory.profile(actor).name();
        for (ProjectMember member : auth.members(projectId))
            if (!member.accountId.equals(actor) && List.of("OWNER", "EDITOR").contains(member.role))
                notifications.notify(member.accountId, author + " dejó una observación en el segundo "
                        + (timestampMs / 1000) + " de la versión " + version.version);
        audit(projectId, actor, "ANNOTATION_CREATED:" + annotation.id);
        return view(annotation, Map.of(actor, author));
    }

    public List<AnnotationView> list(String versionId, String actor) {
        videos.version(versionId, actor);
        List<Annotation> visible = annotations.findByVersionIdOrderByTimestampMsAsc(versionId).stream()
                .filter(a -> !"DELETED".equals(a.status))
                .toList();
        Map<String, String> names = directory.names(visible.stream().map(a -> a.authorId).toList());
        return visible.stream().map(a -> view(a, names)).toList();
    }

    public CommentView comment(String annotationId, String actor, String text) {
        Annotation annotation = annotation(annotationId, actor);
        VideoVersion version = videos.version(annotation.versionId, actor);
        String projectId = projectOf(version);
        auth.allowProject(projectId, actor, "OWNER", "EDITOR", "REVIEWER");
        videos.requireCurrentVersion(version, actor);
        Comment comment = new Comment();
        comment.annotationId = annotationId;
        comment.authorId = actor;
        comment.text = BusinessRules.validText(text);
        comments.save(comment);
        String author = directory.profile(actor).name();
        if (!annotation.authorId.equals(actor))
            notifications.notify(annotation.authorId, author + " respondió tu observación: «" + preview(comment.text) + "»");
        audit(projectId, actor, "COMMENT_CREATED:" + comment.id);
        return new CommentView(comment.id, annotationId, actor, author, comment.text, comment.createdAt);
    }

    public List<CommentView> comments(String annotationId, String actor) {
        annotation(annotationId, actor);
        List<Comment> thread = comments.findByAnnotationIdOrderByCreatedAtAsc(annotationId);
        Map<String, String> names = directory.names(thread.stream().map(c -> c.authorId).toList());
        return thread.stream()
                .map(c -> new CommentView(c.id, c.annotationId, c.authorId, names.getOrDefault(c.authorId, "Cuenta"),
                        c.text, c.createdAt))
                .toList();
    }

    public AnnotationView changeStatus(String annotationId, String actor, String next) {
        Annotation annotation = annotation(annotationId, actor);
        VideoVersion version = videos.version(annotation.versionId, actor);
        String projectId = projectOf(version);
        auth.allowProject(projectId, actor, "OWNER", "EDITOR");
        videos.requireCurrentVersion(version, actor);
        BusinessRules.validFeedbackTransition(annotation.status, next);
        annotation.status = next;
        annotations.save(annotation);
        if (!annotation.authorId.equals(actor)) {
            String who = directory.profile(actor).name();
            String verb = switch (next) {
                case "RESOLVED" -> "resolvió";
                case "IN_PROGRESS" -> "está atendiendo";
                case "REOPENED" -> "reabrió";
                default -> "actualizó";
            };
            notifications.notify(annotation.authorId, who + " " + verb + " tu observación del segundo "
                    + (annotation.timestampMs / 1000));
        }
        audit(projectId, actor, "ANNOTATION_" + next + ":" + annotation.id);
        return view(annotation, directory.names(List.of(annotation.authorId)));
    }

    public void delete(String annotationId, String actor) {
        Annotation annotation = annotation(annotationId, actor);
        VideoVersion version = videos.version(annotation.versionId, actor);
        String projectId = projectOf(version);
        if (actor.equals(annotation.authorId)) auth.allowProject(projectId, actor, "OWNER", "EDITOR", "REVIEWER");
        else auth.allowProject(projectId, actor, "OWNER");
        videos.requireCurrentVersion(version, actor);
        annotation.status = "DELETED";
        annotations.save(annotation);
        audit(projectId, actor, "ANNOTATION_DELETED:" + annotationId);
    }

    public List<AuditEntry> audit(String projectId, String actor) {
        auth.allowProject(projectId, actor, "OWNER");
        var entries = logs.findByProjectIdOrderByCreatedAtDesc(projectId);
        Map<String, String> names = directory.names(entries.stream().map(e -> e.actorId).toList());
        return entries.stream()
                .map(e -> new AuditEntry(e.id, e.actorId, names.getOrDefault(e.actorId, "Cuenta"), e.action, e.createdAt))
                .toList();
    }

    private Annotation annotation(String id, String actor) {
        Annotation annotation = annotations.findById(id).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(annotation.status)) throw new NotFoundException();
        videos.version(annotation.versionId, actor);
        return annotation;
    }

    private String projectOf(VideoVersion version) {
        return videoStore.findById(version.videoId).orElseThrow(NotFoundException::new).projectId;
    }

    private void audit(String projectId, String actor, String action) {
        AuditLog log = new AuditLog();
        log.projectId = projectId;
        log.actorId = actor;
        log.action = action;
        logs.save(log);
    }

    private static AnnotationView view(Annotation a, Map<String, String> names) {
        return new AnnotationView(a.id, a.versionId, a.authorId, names.getOrDefault(a.authorId, "Cuenta"),
                a.timestampMs, a.x, a.y, a.text, a.geometryJson, a.status, a.createdAt);
    }

    private static String preview(String text) {
        return text.length() <= 80 ? text : text.substring(0, 77) + "…";
    }
}
