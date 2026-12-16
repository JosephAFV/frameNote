package com.framenote.common.domain;

/** Otro microservicio no respondió. La operación puede reintentarse. */
public class ServiceUnavailableException extends DomainException {
    public ServiceUnavailableException(String message) { super(message); }
}
