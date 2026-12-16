package com.framenote.common.domain;

/** Base de los errores de negocio. No depende de HTTP: la capa api decide el código de estado. */
public abstract class DomainException extends RuntimeException {
    protected DomainException(String message) { super(message); }
}
