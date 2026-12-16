package com.framenote.identidad.application;

import java.time.Instant;

/** Respuestas de los casos de uso. Son datos planos: la capa api las serializa sin conocer el dominio. */
public final class Views {
    private Views() {}

    public record Session(String accessToken, Instant accessExpiresAt, String refreshToken,
                          Instant refreshExpiresAt, String accountId) {}

    public record Profile(String id, String email, String name, boolean hasPassword, boolean googleLinked,
                          Instant createdAt) {}

    /** Datos mínimos que otros servicios necesitan de una cuenta. */
    public record AccountSummary(String id, String name, String email) {}
}
