package com.framenote.common.domain;

/** Credenciales, tokens o enlaces inválidos o vencidos. */
public class AuthenticationFailedException extends DomainException {
    public AuthenticationFailedException(String message) { super(message); }
}
