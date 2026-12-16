package com.framenote.identidad.application;

import com.framenote.identidad.application.port.*;
import com.framenote.identidad.domain.*;
import com.framenote.common.internal.Notifier;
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



    /** Hash reversible solo para pruebas. */
    static class PlainHasher implements PasswordHasher {
        public String hash(String raw) { return "h:" + raw; }
        public boolean matches(String raw, String hash) { return ("h:" + raw).equals(hash); }
    }

    /** Registra los correos en lugar de llamar al servicio de notificaciones. */
    static class Mailbox implements Notifier {
        final List<String[]> sent = new ArrayList<>();
        public void notify(Collection<String> recipientIds, String message) { }
        public void email(String to, String subject, String body) { sent.add(new String[]{to, subject, body}); }
    }

    /** Sustituye al servicio de espacios: recuerda para qué cuentas se pidió un espacio personal. */
    static class Workspaces implements WorkspaceProvisioner {
        final Map<String, String> created = new LinkedHashMap<>();
        public void createPersonalWorkspace(String accountId, String accountName) { created.put(accountId, accountName); }
    }

    static class MutableClock extends Clock {
        Instant now;
        MutableClock(Instant now) { this.now = now; }
        public ZoneOffset getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
}
