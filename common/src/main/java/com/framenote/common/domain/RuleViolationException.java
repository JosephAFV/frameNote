package com.framenote.common.domain;

/** Una regla de negocio impide completar la operación. */
public class RuleViolationException extends DomainException {
    public RuleViolationException(String message) { super(message); }
}
