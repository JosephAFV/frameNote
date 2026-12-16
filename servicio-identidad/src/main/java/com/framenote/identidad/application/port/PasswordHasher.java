package com.framenote.identidad.application.port;

/** Contrato para calcular y comprobar hashes de contraseña. La aplicación no conoce el algoritmo. */
public interface PasswordHasher {
    String hash(String rawPassword);
    boolean matches(String rawPassword, String hash);
}
