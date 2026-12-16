package com.framenote.common.domain;

/** La cuenta está identificada pero no tiene permiso sobre el recurso. */
public class ForbiddenException extends DomainException {
    public ForbiddenException(String message) { super(message); }
}
