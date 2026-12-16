package com.framenote.common.domain;

public class NotFoundException extends DomainException {
    public NotFoundException() { super("Recurso no encontrado"); }
    public NotFoundException(String message) { super(message); }
}
