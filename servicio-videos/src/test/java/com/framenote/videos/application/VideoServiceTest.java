package com.framenote.videos.application;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.common.domain.ForbiddenException;
import com.framenote.common.domain.RuleViolationException;
import com.framenote.common.internal.Notifier;
import com.framenote.common.tx.TransactionEvents;
import com.framenote.videos.application.port.*;
import com.framenote.videos.application.port.ProjectDirectory.MemberRole;
import com.framenote.videos.application.port.ProjectDirectory.ProjectContext;
import com.framenote.videos.domain.*;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Publicación de versiones con espacios, disco y notificaciones sustituidos por dobles. */
class VideoServiceTest {
    final Map<String, Video> videoRows = new LinkedHashMap<>();
    final Map<String, VideoVersion> versionRows = new LinkedHashMap<>();
    final Map<String, String> roles = new HashMap<>(Map.of("ana", "OWNER", "luis", "REVIEWER", "eva", "EDITOR"));
    final List<String> reserved = new ArrayList<>();
    final List<String> released = new ArrayList<>();
    final List<String> stored = new ArrayList<>();
    final List<Runnable> rollbacks = new ArrayList<>();
    final List<String> notified = new ArrayList<>();
    final List<String> links = new ArrayList<>();
    boolean diskFails;
    VideoService service;
    Video video;

    @BeforeEach
    void setUp() {
        ProjectDirectory projects = new ProjectDirectory() {
            public ProjectContext context(String projectId, String account) {
                String role = roles.get(account);
                if (role == null) throw new ForbiddenException("Sin acceso al proyecto");
                List<MemberRole> members = roles.entrySet().stream().map(e -> new MemberRole(e.getKey(), e.getValue())).toList();
                return new ProjectContext(projectId, "w1", "Spot", "EDITING", true, role, members);
            }
            public void reserveStorage(String projectId, String account, long bytes) { reserved.add(account + ":" + bytes); }
            public void releaseStorage(String projectId, long bytes) { released.add(String.valueOf(bytes)); }
            public void record(String projectId, String actor, String action) { }
        };
        VideoStore videos = new VideoStore() {
            public Optional<Video> findById(String id) { return Optional.ofNullable(videoRows.get(id)); }
            public boolean existsByIdAndStatus(String id, String status) { return false; }
            public <S extends Video> S save(S v) { videoRows.put(v.id, v); return v; }
            public List<Video> findByProjectId(String p) { return videoRows.values().stream().filter(v -> p.equals(v.projectId)).toList(); }
        };
        VideoVersionStore versions = new VideoVersionStore() {
            public Optional<VideoVersion> findById(String id) { return Optional.ofNullable(versionRows.get(id)); }
            public boolean existsByIdAndStatus(String id, String status) { return false; }
            public Optional<String> findVideoIdById(String id) { return findById(id).map(v -> v.videoId); }
            public List<VideoVersion> findByStatus(String s) { return versionRows.values().stream().filter(v -> s.equals(v.status)).toList(); }
            public List<VideoVersion> findByVideoIdOrderByVersionDesc(String id) {
                return versionRows.values().stream().filter(v -> id.equals(v.videoId))
                        .sorted(Comparator.comparingInt((VideoVersion v) -> v.version).reversed()).toList();
            }
            public boolean existsAvailableInProject(String p) { return false; }
            public <S extends VideoVersion> S save(S v) { versionRows.put(v.id, v); return v; }
        };
        MediaStorage storage = new MediaStorage() {
            public void save(String key, MediaContent c) throws java.io.IOException {
                if (diskFails) throw new java.io.IOException("disco lleno");
                stored.add(key);
            }
            public void delete(String key) { stored.remove(key); }
        };
        TransactionEvents tx = new TransactionEvents() {
            public void afterCommit(Runnable a) { a.run(); }
            public void afterRollback(Runnable a) { rollbacks.add(a); }
        };
        Notifier notifier = new Notifier() {
            public void notify(Collection<String> ids, String message) { notified.addAll(ids); }
            public void notify(Collection<String> ids, String message, String link) { notified.addAll(ids); links.add(link); }
            public void email(String to, String subject, String body) { }
        };
        MediaUrlSigner signer = new MediaUrlSigner() {
            public String signature(String id, Instant e) { return "sig"; }
            public boolean verify(String id, long e, String s) { return "sig".equals(s); }
        };
        service = new VideoService(projects, videos, versions, storage, c -> new MediaInspector.MediaInfo(true, 12_000L),
                signer, tx, notifier, new ApplicationSettings(Duration.ofHours(1)),
                Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC));
        video = service.create("p1", "eva", "Corte final");
    }

    static MediaContent file(int bytes) {
        return new MediaContent() {
            public long size() { return bytes; }
            public InputStream open() { return new ByteArrayInputStream(new byte[bytes]); }
        };
    }

    @Test
    void newVersionKeepsChangeNotesAndNotifiesTheRestOfTheTeam() {
        VideoVersion v1 = service.upload(video.id, "eva", null, file(500), "  Color corregido  ");
        assertEquals(1, v1.version);
        assertEquals("Color corregido", v1.changeNotes);
        assertEquals(12_000, v1.durationMs, "la duración se lee del archivo");
        assertEquals(List.of("eva:500"), reserved);
        assertEquals(Set.of("ana", "luis"), new HashSet<>(notified), "no se avisa a quien sube");
        assertEquals(List.of("/versions/" + v1.id), links);
        assertEquals(2, service.upload(video.id, "eva", null, file(10), null).version);
    }

    @Test
    void reviewersCannotUploadAndFailedWritesReturnTheQuota() {
        assertThrows(ForbiddenException.class, () -> service.upload(video.id, "luis", null, file(5), null));
        assertThrows(RuleViolationException.class, () -> service.upload(video.id, "eva", null, file(5), "x".repeat(1001)));
        diskFails = true;
        assertThrows(RuleViolationException.class, () -> service.upload(video.id, "eva", null, file(700), null));
        rollbacks.forEach(Runnable::run); // la transacción se revierte
        assertEquals(List.of("700"), released, "la cuota reservada se devuelve");
    }

    @Test
    void latestVersionsSkipDeletedContent() {
        VideoVersion v1 = service.upload(video.id, "eva", null, file(5), null);
        VideoVersion v2 = service.upload(video.id, "eva", null, file(5), null);
        assertEquals(v2.id, service.latestVersions("p1").getFirst().versionId());
        service.deleteVersion(v2.id, "ana");
        assertEquals(v1.id, service.latestVersions("p1").getFirst().versionId());
        service.deleteVideo(video.id, "ana");
        assertTrue(service.latestVersions("p1").isEmpty());
    }
}
