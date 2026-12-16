package com.framenote.identidad.domain;

import java.time.Instant;

/** Sesión de larga duración. Solo se guarda el hash del token; el valor viaja en una cookie HttpOnly. */
public class RefreshToken {
    public String id = java.util.UUID.randomUUID().toString();
    public String accountId;
    public String tokenHash;
    public Instant expiresAt;
    public Instant revokedAt;
    /** Token que reemplazó a este al rotar. Permite detectar reutilización. */
    public String replacedBy;
    public Instant createdAt = Instant.now();

    public RefreshToken() {}

    public boolean active(Instant now) { return revokedAt == null && expiresAt.isAfter(now); }
}
