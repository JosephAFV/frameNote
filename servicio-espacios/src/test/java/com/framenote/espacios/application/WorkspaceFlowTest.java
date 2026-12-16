package com.framenote.espacios.application;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.common.domain.Plan;
import com.framenote.common.domain.RuleViolationException;
import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.Notifier;
import com.framenote.espacios.application.Views.WorkspaceAccess;
import com.framenote.espacios.application.port.*;
import com.framenote.espacios.domain.*;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Casos de uso de espacios con adaptadores en memoria: sin Spring, sin base de datos y sin otros servicios. */
class WorkspaceFlowTest {
    static class Table<T> {
        final Map<String, T> rows = new LinkedHashMap<>();
        final Function<T, String> id;
        Table(Function<T, String> id) { this.id = id; }
        <S extends T> S put(S row) { rows.put(id.apply(row), row); return row; }
        List<T> where(java.util.function.Predicate<T> f) { return rows.values().stream().filter(f).toList(); }
    }

    final Table<Workspace> ws = new Table<>(w -> w.id);
    final Table<Membership> ms = new Table<>(m -> m.id);
    final Table<Project> ps = new Table<>(p -> p.id);
    final Table<ProjectMember> pms = new Table<>(m -> m.id);

    final WorkspaceStore workspaces = new WorkspaceStore() {
        public Optional<Workspace> findById(String id) { return Optional.ofNullable(ws.rows.get(id)); }
        public List<Workspace> findByOwnerId(String o) { return ws.where(w -> o.equals(w.ownerId)); }
        public Optional<Workspace> lockById(String id) { return findById(id); }
        public List<Workspace> findByPlanNotAndPlanExpiresAtBefore(String plan, Instant t) {
            return ws.where(w -> !plan.equals(w.plan) && w.planExpiresAt != null && w.planExpiresAt.isBefore(t));
        }
        public <S extends Workspace> S save(S e) { return ws.put(e); }
    };
    final MembershipStore memberships = new MembershipStore() {
        public Optional<Membership> findById(String id) { return Optional.ofNullable(ms.rows.get(id)); }
        public List<Membership> findByWorkspaceId(String w) { return ms.where(m -> w.equals(m.workspaceId)); }
        public List<Membership> findByAccountId(String a) { return ms.where(m -> a.equals(m.accountId)); }
        public Optional<Membership> findByWorkspaceIdAndAccountId(String w, String a) {
            return ms.where(m -> w.equals(m.workspaceId) && a.equals(m.accountId)).stream().findFirst();
        }
        public <S extends Membership> S save(S e) { return ms.put(e); }
        public void delete(Membership e) { ms.rows.remove(e.id); }
    };
    final ProjectStore projects = new ProjectStore() {
        public Optional<Project> findById(String id) { return Optional.ofNullable(ps.rows.get(id)); }
        public Optional<String> findStatusById(String id) { return findById(id).map(p -> p.status); }
        public boolean existsByIdAndStatus(String id, String s) { return findById(id).filter(p -> s.equals(p.status)).isPresent(); }
        public <S extends Project> S save(S e) { return ps.put(e); }
        public List<Project> findByWorkspaceId(String w) { return ps.where(p -> w.equals(p.workspaceId)); }
        public long countByWorkspaceIdAndStatusNot(String w, String s) { return ps.where(p -> w.equals(p.workspaceId) && !s.equals(p.status)).size(); }
    };
    final ProjectMemberStore members = new ProjectMemberStore() {
        public Optional<ProjectMember> findById(String id) { return Optional.ofNullable(pms.rows.get(id)); }
        public Optional<ProjectMember> findByProjectIdAndAccountId(String p, String a) {
            return pms.where(m -> p.equals(m.projectId) && a.equals(m.accountId)).stream().findFirst();
        }
        public List<ProjectMember> findByProjectId(String p) { return pms.where(m -> p.equals(m.projectId)); }
        public List<ProjectMember> findByAccountId(String a) { return pms.where(m -> a.equals(m.accountId)); }
        public <S extends ProjectMember> S save(S e) { return pms.put(e); }
        public void delete(ProjectMember e) { pms.rows.remove(e.id); }
    };

    final List<String> notified = new ArrayList<>();
    final Notifier notifier = new Notifier() {
        public void notify(Collection<String> ids, String message) { notified.addAll(ids); }
        public void email(String to, String subject, String body) { }
    };
    final AccountDirectory directory = new AccountDirectory() {
        public Map<String, AccountSummary> byIds(Collection<String> ids) { return Map.of(); }
        public Optional<AccountSummary> byEmail(String email) { return Optional.empty(); }
    };

    Instant now = Instant.parse("2026-12-01T10:00:00Z");
    WorkspaceService access;
    StorageService storage;
    PlanService plans;
    String workspaceId;
    String projectId;

    @BeforeEach
    void setUp() {
        Clock clock = new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId z) { return this; }
            public Instant instant() { return now; }
        };
        access = new WorkspaceService(workspaces, memberships, projects, members);
        storage = new StorageService(access, workspaces, projects);
        PlanExtensionStore extensions = new PlanExtensionStore() {
            final Map<String, PlanExtension> rows = new HashMap<>();
            public Optional<PlanExtension> findById(String id) { return Optional.ofNullable(rows.get(id)); }
            public <S extends PlanExtension> S save(S e) { rows.put(e.id, e); return e; }
        };
        plans = new PlanService(workspaces, extensions, notifier, directory, new ApplicationSettings("http://localhost", Duration.ofDays(7)), clock);

        WorkspaceAccess created = access.createPersonalWorkspace("ana", "Ana");
        workspaceId = created.id();
        Project project = new Project();
        project.workspaceId = workspaceId;
        project.name = "Corto";
        project.status = "EDITING";
        projects.save(project);
        projectId = project.id;
        ProjectMember owner = new ProjectMember();
        owner.projectId = projectId;
        owner.accountId = "ana";
        owner.role = "OWNER";
        members.save(owner);
    }

    @Test
    void personalWorkspaceIsCreatedOnce() {
        assertEquals(workspaceId, access.createPersonalWorkspace("ana", "Ana").id());
        assertEquals(1, ws.rows.size());
        assertEquals("FREE", ws.rows.get(workspaceId).plan);
    }

    @Test
    void storageIsReservedAndReleased() {
        storage.reserve(projectId, "ana", 100);
        assertEquals(100, ws.rows.get(workspaceId).usedBytes);
        long tooBig = Plan.FREE.maxStorageBytes();
        assertThrows(RuleViolationException.class, () -> storage.reserve(projectId, "ana", tooBig));
        storage.release(projectId, 500);
        assertEquals(0, ws.rows.get(workspaceId).usedBytes, "nunca queda en negativo");
    }

    @Test
    void paidPlanExpiresBackToFree() {
        plans.extend(workspaceId, "PRO", "pago-1");
        Instant expiry = ws.rows.get(workspaceId).planExpiresAt;
        plans.extend(workspaceId, "PRO", "pago-1");
        assertEquals(expiry, ws.rows.get(workspaceId).planExpiresAt, "un reintento del mismo pago no extiende");
        assertEquals("PRO", ws.rows.get(workspaceId).plan);
        now = now.plus(Duration.ofDays(31));
        assertEquals(1, plans.expirePlans());
        assertEquals("FREE", ws.rows.get(workspaceId).plan);
        assertEquals(List.of("ana"), notified);
    }
}
