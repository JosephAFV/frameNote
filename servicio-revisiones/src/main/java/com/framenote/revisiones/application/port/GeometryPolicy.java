package com.framenote.revisiones.application.port;

/** Valida la estructura del dibujo (paths y colors) enviado por el navegador. */
public interface GeometryPolicy {
    void validate(String geometryJson);
}
