package com.framenote.identidad.domain;

import java.time.Instant;

public class Account {
    public String id = java.util.UUID.randomUUID().toString();
    public String email;
    /** Nulo cuando la cuenta solo usa Google. */
    public String passwordHash;
    public String name;
    /** Identificador estable ("sub") de la cuenta de Google vinculada. */
    public String googleSubject;
    public boolean emailVerified;
    public Instant createdAt = Instant.now();

    public Account() {}

    public boolean hasPassword() { return passwordHash != null && !passwordHash.isBlank(); }
}
