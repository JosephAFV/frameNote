package com.framenote.identidad.application;

import java.time.Instant;

/** Respuestas de los casos de uso. El JWT de acceso lo firma exclusivamente el API Gateway. */
public final class Views {
    private Views() {}

    public record Session(String accountId, String email, String name, String refreshToken, Instant refreshExpiresAt) {}

    public record Profile(String id, String email, String name, boolean hasPassword, boolean googleLinked,
                          Instant createdAt) {}

    /** Datos mínimos que otros servicios necesitan de una cuenta. */
    public record AccountSummary(String id, String name, String email) {}
}
