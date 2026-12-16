package com.framenote.identidad.application.port;

/** Verifica una credencial emitida por un proveedor externo (Google). */
public interface ExternalIdentityVerifier {
    boolean enabled();

    /** @throws com.framenote.common.domain.AuthenticationFailedException si la credencial no es válida */
    ExternalIdentity verify(String credential);

    record ExternalIdentity(String subject, String email, boolean emailVerified, String name) {}
}
