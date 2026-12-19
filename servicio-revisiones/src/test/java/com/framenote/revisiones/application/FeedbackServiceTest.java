package com.framenote.revisiones.application;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.common.domain.ForbiddenException;
import com.framenote.common.domain.RuleViolationException;
import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.Notifier;
import com.framenote.revisiones.application.port.*;
import com.framenote.revisiones.application.port.ReviewContext.Member;
import com.framenote.revisiones.application.port.ReviewContext.VersionInfo;
import com.framenote.revisiones.domain.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Observaciones con los demás servicios sustituidos por dobles en memoria. */
class FeedbackServiceTest {
    final Map<String, Annotation> annotationRows = new LinkedHashMap<>();
    final Map<String, Comment> commentRows = new LinkedHashMap<>();
    final Map<String, String> roles = new HashMap<>(Map.of("ana", "OWNER", "luis", "REVIEWER"));
    final List<String> notified = new ArrayList<>();
    final List<String> audit = new ArrayList<>();
    boolean latest = true;
    boolean editable = true;
    FeedbackService feedback;

    @BeforeEach
    void setUp() {
        ReviewContext context = new ReviewContext() {
            public VersionInfo version(String id, String account) {
                String role = roles.get(account);
                if (role == null) throw new ForbiddenException("Sin acceso al proyecto");
                return new VersionInfo(id, "video", "proyecto", 2, 30_000, "AVAILABLE", latest, editable, role);
            }
            public List<Member> members(String projectId, String account) {
                if (!roles.containsKey(account)) throw new ForbiddenException("Sin acceso al proyecto");
                return roles.entrySet().stream().map(e -> new Member(e.getKey(), e.getValue())).toList();
            }
            public void record(String projectId, String actor, String action) { audit.add(action); }
            public List<LatestVersion> latestVersions(String projectId) {
                return List.of(new LatestVersion("video", "Corte final", "v2", 2));
            }
        };
        AnnotationStore annotations = new AnnotationStore() {
            public Optional<Annotation> findById(String id) { return Optional.ofNullable(annotationRows.get(id)); }
            public List<Annotation> findByVersionIdOrderByTimestampMsAsc(String v) {
                return annotationRows.values().stream().filter(a -> v.equals(a.versionId)).toList();
            }
            public <S extends Annotation> S save(S a) { annotationRows.put(a.id, a); return a; }
        };
        CommentStore comments = new CommentStore() {
            public Optional<Comment> findById(String id) { return Optional.ofNullable(commentRows.get(id)); }
            public List<Comment> findByAnnotationIdOrderByCreatedAtAsc(String a) {
                return commentRows.values().stream().filter(c -> a.equals(c.annotationId)).toList();
            }
            public <S extends Comment> S save(S c) { commentRows.put(c.id, c); return c; }
        };
        Notifier notifier = new Notifier() {
            public void notify(Collection<String> ids, String message) { notified.addAll(ids); }
            public void email(String to, String subject, String body) { }
        };
        AccountDirectory directory = new AccountDirectory() {
            public Map<String, AccountSummary> byIds(Collection<String> ids) {
                Map<String, AccountSummary> found = new HashMap<>();
                ids.forEach(id -> found.put(id, new AccountSummary(id, id.toUpperCase(), id + "@example.com")));
                return found;
            }
            public Optional<AccountSummary> byEmail(String email) { return Optional.empty(); }
        };
        feedback = new FeedbackService(context, annotations, comments, notifier, directory, json -> { });
    }

    @Test
    void reviewerAnnotatesAndOwnerIsNotified() {
        var view = feedback.annotate("v2", "luis", 12_000, 0.5, 0.5, "Subir el audio", null);
        assertEquals("LUIS", view.authorName());
        assertEquals(List.of("ana"), notified);
        assertEquals(1, audit.size());
        assertThrows(RuleViolationException.class, () -> feedback.annotate("v2", "luis", 30_000, null, null, "tarde", null));
        assertThrows(ForbiddenException.class, () -> feedback.annotate("v2", "intruso", 1000, null, null, "hola", null));
    }

    @Test
    void reviewerCannotResolveAndOldVersionsAreReadOnly() {
        var view = feedback.annotate("v2", "luis", 1000, null, null, "Corte brusco", null);
        assertThrows(ForbiddenException.class, () -> feedback.changeStatus(view.id(), "luis", "RESOLVED"));
        assertEquals("RESOLVED", feedback.changeStatus(view.id(), "ana", "RESOLVED").status());
        latest = false;
        assertThrows(RuleViolationException.class, () -> feedback.comment(view.id(), "ana", "Listo"));
    }

    @Test
    void feedbackRules() {
        assertThrows(RuleViolationException.class, () -> BusinessRules.validCoordinates(2.0, 0.4));
        assertThrows(RuleViolationException.class, () -> BusinessRules.validCoordinates(0.5, null));
        assertDoesNotThrow(() -> BusinessRules.validFeedbackTransition("RESOLVED", "REOPENED"));
        assertThrows(RuleViolationException.class, () -> BusinessRules.validFeedbackTransition("PENDING", "REOPENED"));
    }

    @Test
    void summaryCountsOnlyTheLatestVersionByStatus() {
        var a = feedback.annotate("v2", "luis", 1000, null, null, "Subir audio", null);
        var b = feedback.annotate("v2", "luis", 2000, null, null, "Corte brusco", null);
        feedback.annotate("v2", "luis", 3000, null, null, "Logo", null);
        feedback.annotate("v1-vieja", "luis", 1000, null, null, "De otra versión", null);
        feedback.changeStatus(a.id(), "ana", "RESOLVED");
        feedback.changeStatus(b.id(), "ana", "IN_PROGRESS");
        var summary = feedback.summary("proyecto", "ana");
        assertEquals(1, summary.open());
        assertEquals(1, summary.inProgress());
        assertEquals(1, summary.resolved());
        assertEquals(2, summary.unresolved());
        assertEquals(33, summary.progress());
        assertThrows(ForbiddenException.class, () -> feedback.summary("proyecto", "intruso"));
    }
}
