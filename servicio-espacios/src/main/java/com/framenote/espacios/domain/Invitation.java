package com.framenote.espacios.domain;

import java.time.Instant;

/** Invitación por correo para una persona que todavía no tiene cuenta. */
public class Invitation {
    public String id = java.util.UUID.randomUUID().toString();
    public String projectId;
    public String email;
    public String invitedBy;
    public String tokenHash;
    public String role;
    public Instant expiresAt;
    public boolean revoked;
    public Instant acceptedAt;
    public Instant createdAt = Instant.now();

    public Invitation() {}

    public boolean usable(Instant now) {
        return !revoked && acceptedAt == null && expiresAt != null && expiresAt.isAfter(now);
    }
}
