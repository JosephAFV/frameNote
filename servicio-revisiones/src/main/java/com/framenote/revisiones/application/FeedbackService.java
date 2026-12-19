package com.framenote.revisiones.application;

import com.framenote.common.domain.*;
import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.Notifier;
import com.framenote.revisiones.application.Views.*;
import com.framenote.revisiones.application.port.*;
import com.framenote.revisiones.application.port.ReviewContext.VersionInfo;
import com.framenote.revisiones.domain.*;
import java.util.List;
import java.util.Map;

/**
 * Observaciones sobre un instante de la versión, conversación y seguimiento. La versión, su proyecto y el rol
 * de la cuenta se consultan a videos y espacios ({@link ReviewContext}).
 */
public class FeedbackService {
    private final ReviewContext context;
    private final AnnotationStore annotations;
    private final CommentStore comments;
    private final Notifier notifications;
    private final AccountDirectory directory;
    private final GeometryPolicy geometry;

    public FeedbackService(ReviewContext context, AnnotationStore annotations, CommentStore comments,
                           Notifier notifications, AccountDirectory directory, GeometryPolicy geometry) {
        this.context = context;
        this.annotations = annotations;
        this.comments = comments;
        this.notifications = notifications;
        this.directory = directory;
        this.geometry = geometry;
    }

    public AnnotationView annotate(String versionId, String actor, long timestampMs, Double x, Double y,
                                   String text, String geometryJson) {
        VersionInfo version = context.version(versionId, actor);
        allow(version, "OWNER", "EDITOR", "REVIEWER");
        requireCurrent(version);
        if (!"AVAILABLE".equals(version.status())) throw new RuleViolationException("Versión no disponible");
        BusinessRules.validTimestamp(timestampMs, version.durationMs());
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

        String author = directory.name(actor);
        List<String> recipients = context.members(version.projectId(), actor).stream()
                .filter(m -> !m.accountId().equals(actor) && List.of("OWNER", "EDITOR").contains(m.role()))
                .map(ReviewContext.Member::accountId)
                .toList();
        notifications.notify(recipients, author + " dejó una observación en el segundo "
                + (timestampMs / 1000) + " de la versión " + version.version(), "/versions/" + versionId);
        context.record(version.projectId(), actor, "ANNOTATION_CREATED:" + annotation.id);
        return view(annotation, Map.of(actor, author));
    }

    public List<AnnotationView> list(String versionId, String actor) {
        context.version(versionId, actor);
        List<Annotation> visible = annotations.findByVersionIdOrderByTimestampMsAsc(versionId).stream()
                .filter(a -> !"DELETED".equals(a.status))
                .toList();
        Map<String, String> names = directory.names(visible.stream().map(a -> a.authorId).toList());
        return visible.stream().map(a -> view(a, names)).toList();
    }

    public CommentView comment(String annotationId, String actor, String text) {
        Annotation annotation = annotation(annotationId);
        VersionInfo version = context.version(annotation.versionId, actor);
        allow(version, "OWNER", "EDITOR", "REVIEWER");
        requireCurrent(version);
        Comment comment = new Comment();
        comment.annotationId = annotationId;
        comment.authorId = actor;
        comment.text = BusinessRules.validText(text);
        comments.save(comment);
        String author = directory.name(actor);
        if (!annotation.authorId.equals(actor))
            notifications.notify(annotation.authorId, author + " respondió tu observación: «" + preview(comment.text) + "»",
                    "/versions/" + annotation.versionId);
        context.record(version.projectId(), actor, "COMMENT_CREATED:" + comment.id);
        return new CommentView(comment.id, annotationId, actor, author, comment.text, comment.createdAt);
    }

    public List<CommentView> comments(String annotationId, String actor) {
        Annotation annotation = annotation(annotationId);
        context.version(annotation.versionId, actor);
        List<Comment> thread = comments.findByAnnotationIdOrderByCreatedAtAsc(annotationId);
        Map<String, String> names = directory.names(thread.stream().map(c -> c.authorId).toList());
        return thread.stream()
                .map(c -> new CommentView(c.id, c.annotationId, c.authorId, names.getOrDefault(c.authorId, "Cuenta"),
                        c.text, c.createdAt))
                .toList();
    }

    public AnnotationView changeStatus(String annotationId, String actor, String next) {
        Annotation annotation = annotation(annotationId);
        VersionInfo version = context.version(annotation.versionId, actor);
        allow(version, "OWNER", "EDITOR");
        requireCurrent(version);
        BusinessRules.validFeedbackTransition(annotation.status, next);
        annotation.status = next;
        annotations.save(annotation);
        if (!annotation.authorId.equals(actor)) {
            String who = directory.name(actor);
            String verb = switch (next) {
                case "RESOLVED" -> "resolvió";
                case "IN_PROGRESS" -> "está atendiendo";
                case "REOPENED" -> "reabrió";
                default -> "actualizó";
            };
            notifications.notify(annotation.authorId, who + " " + verb + " tu observación del segundo "
                    + (annotation.timestampMs / 1000), "/versions/" + annotation.versionId);
        }
        context.record(version.projectId(), actor, "ANNOTATION_" + next + ":" + annotation.id);
        return view(annotation, directory.names(List.of(annotation.authorId)));
    }

    public void delete(String annotationId, String actor) {
        Annotation annotation = annotation(annotationId);
        VersionInfo version = context.version(annotation.versionId, actor);
        if (actor.equals(annotation.authorId)) allow(version, "OWNER", "EDITOR", "REVIEWER");
        else allow(version, "OWNER");
        requireCurrent(version);
        annotation.status = "DELETED";
        annotations.save(annotation);
        context.record(version.projectId(), actor, "ANNOTATION_DELETED:" + annotationId);
    }

    /** Avance de la revisión del proyecto para quien participa en él. */
    public ReviewSummary summary(String projectId, String actor) {
        context.members(projectId, actor); // comprueba el acceso (403/404 si no participa)
        return summary(projectId);
    }

    /** Avance de la revisión sin comprobar permisos: lo usa espacios para la regla de aprobación. */
    public ReviewSummary summary(String projectId) {
        List<VideoReview> videos = new java.util.ArrayList<>();
        int open = 0, inProgress = 0, resolved = 0;
        for (ReviewContext.LatestVersion latest : context.latestVersions(projectId)) {
            int o = 0, p = 0, r = 0;
            for (Annotation a : annotations.findByVersionIdOrderByTimestampMsAsc(latest.versionId())) {
                switch (a.status) {
                    case "PENDING", "REOPENED" -> o++;
                    case "IN_PROGRESS" -> p++;
                    case "RESOLVED" -> r++;
                    default -> { }
                }
            }
            videos.add(new VideoReview(latest.videoId(), latest.videoTitle(), latest.versionId(), latest.version(), o, p, r));
            open += o;
            inProgress += p;
            resolved += r;
        }
        return ReviewSummary.of(open, inProgress, resolved, videos);
    }

    private Annotation annotation(String id) {
        Annotation annotation = annotations.findById(id).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(annotation.status)) throw new NotFoundException();
        return annotation;
    }

    private static void allow(VersionInfo version, String... roles) {
        if (version.role() == null) throw new ForbiddenException("Sin acceso al proyecto");
        if (!version.hasRole(roles)) throw new ForbiddenException("Tu rol no permite esta acción");
    }

    /** Las observaciones solo se escriben sobre la versión más reciente de un proyecto editable. */
    private static void requireCurrent(VersionInfo version) {
        if (!version.editable()) throw new RuleViolationException("Proyecto no editable: está aprobado o archivado");
        if (!version.latest()) throw new RuleViolationException("La versión anterior es de solo lectura");
    }

    private static AnnotationView view(Annotation a, Map<String, String> names) {
        return new AnnotationView(a.id, a.versionId, a.authorId, names.getOrDefault(a.authorId, "Cuenta"),
                a.timestampMs, a.x, a.y, a.text, a.geometryJson, a.status, a.createdAt);
    }

    private static String preview(String text) {
        return text.length() <= 80 ? text : text.substring(0, 77) + "…";
    }
}
