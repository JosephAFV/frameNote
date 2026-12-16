package com.framenote.application;

import com.framenote.application.port.*;
import com.framenote.domain.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

/** Adaptadores en memoria: prueban los casos de uso sin Spring ni PostgreSQL (beneficio de Onion). */
final class InMemory {
    private InMemory() {}

    static class Table<T> {
        final Map<String, T> rows = new LinkedHashMap<>();
        private final Function<T, String> id;
        Table(Function<T, String> id) { this.id = id; }
        <S extends T> S put(S row) { rows.put(id.apply(row), row); return row; }
        Optional<T> get(String key) { return Optional.ofNullable(rows.get(key)); }
        List<T> where(Predicate<T> filter) { return rows.values().stream().filter(filter).toList(); }
        Optional<T> first(Predicate<T> filter) { return rows.values().stream().filter(filter).findFirst(); }
        void remove(T row) { rows.remove(id.apply(row)); }
    }

    static class Accounts extends Table<Account> implements AccountStore {
        Accounts() { super(a -> a.id); }
        public Optional<Account> findById(String id) { return get(id); }
        public Optional<Account> findByEmail(String email) { return first(a -> email.equals(a.email)); }
        public Optional<Account> findByGoogleSubject(String s) { return first(a -> s.equals(a.googleSubject)); }
        public List<Account> findAllById(Iterable<String> ids) {
            Set<String> wanted = new HashSet<>(); ids.forEach(wanted::add); return where(a -> wanted.contains(a.id));
        }
        public <S extends Account> S save(S e) { return put(e); }
    }

    static class Workspaces extends Table<Workspace> implements WorkspaceStore {
        Workspaces() { super(w -> w.id); }
        public Optional<Workspace> findById(String id) { return get(id); }
        public List<Workspace> findByOwnerId(String owner) { return where(w -> owner.equals(w.ownerId)); }
        public Optional<Workspace> lockById(String id) { return get(id); }
        public List<Workspace> findByPlanNotAndPlanExpiresAtBefore(String plan, Instant t) {
            return where(w -> !plan.equals(w.plan) && w.planExpiresAt != null && w.planExpiresAt.isBefore(t));
        }
        public <S extends Workspace> S save(S e) { return put(e); }
    }

    static class Memberships extends Table<Membership> implements MembershipStore {
        Memberships() { super(m -> m.id); }
        public Optional<Membership> findById(String id) { return get(id); }
        public List<Membership> findByWorkspaceId(String w) { return where(m -> w.equals(m.workspaceId)); }
        public List<Membership> findByAccountId(String a) { return where(m -> a.equals(m.accountId)); }
        public Optional<Membership> findByWorkspaceIdAndAccountId(String w, String a) {
            return first(m -> w.equals(m.workspaceId) && a.equals(m.accountId));
        }
        public <S extends Membership> S save(S e) { return put(e); }
        public void delete(Membership e) { remove(e); }
    }

    static class Projects extends Table<Project> implements ProjectStore {
        Projects() { super(p -> p.id); }
        public Optional<Project> findById(String id) { return get(id); }
        public Optional<String> findStatusById(String id) { return get(id).map(p -> p.status); }
        public boolean existsByIdAndStatus(String id, String s) { return get(id).filter(p -> s.equals(p.status)).isPresent(); }
        public <S extends Project> S save(S e) { return put(e); }
        public List<Project> findByWorkspaceId(String w) { return where(p -> w.equals(p.workspaceId)); }
        public long countByWorkspaceIdAndStatusNot(String w, String s) { return where(p -> w.equals(p.workspaceId) && !s.equals(p.status)).size(); }
    }

    static class ProjectMembers extends Table<ProjectMember> implements ProjectMemberStore {
        ProjectMembers() { super(m -> m.id); }
        public Optional<ProjectMember> findById(String id) { return get(id); }
        public Optional<ProjectMember> findByProjectIdAndAccountId(String p, String a) {
            return first(m -> p.equals(m.projectId) && a.equals(m.accountId));
        }
        public List<ProjectMember> findByProjectId(String p) { return where(m -> p.equals(m.projectId)); }
        public List<ProjectMember> findByAccountId(String a) { return where(m -> a.equals(m.accountId)); }
        public <S extends ProjectMember> S save(S e) { return put(e); }
        public void delete(ProjectMember e) { remove(e); }
    }

    static class RefreshTokens extends Table<RefreshToken> implements RefreshTokenStore {
        RefreshTokens() { super(t -> t.id); }
        public Optional<RefreshToken> findByTokenHash(String h) { return first(t -> h.equals(t.tokenHash)); }
        public List<RefreshToken> findByAccountIdAndRevokedAtIsNull(String a) { return where(t -> a.equals(t.accountId) && t.revokedAt == null); }
        public List<RefreshToken> findByExpiresAtBefore(Instant m) { return where(t -> t.expiresAt.isBefore(m)); }
        public <S extends RefreshToken> S save(S e) { return put(e); }
        public void delete(RefreshToken e) { remove(e); }
    }

    static class OneTimeTokens extends Table<OneTimeToken> implements OneTimeTokenStore {
        OneTimeTokens() { super(t -> t.id); }
        public Optional<OneTimeToken> findByTokenHash(String h) { return first(t -> h.equals(t.tokenHash)); }
        public List<OneTimeToken> findByAccountIdAndPurposeAndUsedAtIsNull(String a, String p) {
            return where(t -> a.equals(t.accountId) && p.equals(t.purpose) && t.usedAt == null);
        }
        public <S extends OneTimeToken> S save(S e) { return put(e); }
    }

    static class Payments extends Table<Payment> implements PaymentStore {
        Payments() { super(p -> p.id); }
        public Optional<Payment> findById(String id) { return get(id); }
        public Optional<Payment> lockById(String id) { return get(id); }
        public List<Payment> findByWorkspaceIdOrderByCreatedAtDesc(String w) { return where(p -> w.equals(p.workspaceId)); }
        public <S extends Payment> S save(S e) { return put(e); }
    }

    static class Notifications extends Table<Notification> implements NotificationStore {
        Notifications() { super(n -> n.id); }
        public Optional<Notification> findById(String id) { return get(id); }
        public List<Notification> findTop100ByRecipientIdOrderByCreatedAtDesc(String r) { return where(n -> r.equals(n.recipientId)); }
        public List<Notification> findByRecipientIdAndReadFlagFalse(String r) { return where(n -> r.equals(n.recipientId) && !n.readFlag); }
        public long countByRecipientIdAndReadFlagFalse(String r) { return findByRecipientIdAndReadFlagFalse(r).size(); }
        public <S extends Notification> S save(S e) { return put(e); }
    }

    /** Hash reversible solo para pruebas. */
    static class PlainHasher implements PasswordHasher {
        public String hash(String raw) { return "h:" + raw; }
        public boolean matches(String raw, String hash) { return ("h:" + raw).equals(hash); }
    }

    static class Mailbox implements EmailSender {
        final List<String[]> sent = new ArrayList<>();
        public void send(String to, String subject, String body) { sent.add(new String[]{to, subject, body}); }
    }

    /** Ejecuta las acciones post-commit de inmediato, como si la transacción se confirmara. */
    static class ImmediateTransactions implements TransactionEvents {
        public void afterCommit(Runnable action) { action.run(); }
        public void afterRollback(Runnable action) { }
    }

    static class MutableClock extends Clock {
        Instant now;
        MutableClock(Instant now) { this.now = now; }
        public ZoneOffset getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
}
