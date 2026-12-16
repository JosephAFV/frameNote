package com.framenote.identidad.domain;

import java.time.Instant;

/** Token de un solo uso, por ejemplo para restablecer la contraseña. */
public class OneTimeToken {
    public static final String PASSWORD_RESET = "PASSWORD_RESET";

    public String id = java.util.UUID.randomUUID().toString();
    public String accountId;
    public String purpose;
    public String tokenHash;
    public Instant expiresAt;
    public Instant usedAt;
    public Instant createdAt = Instant.now();

    public OneTimeToken() {}

    public boolean usable(Instant now) { return usedAt == null && expiresAt.isAfter(now); }
}
