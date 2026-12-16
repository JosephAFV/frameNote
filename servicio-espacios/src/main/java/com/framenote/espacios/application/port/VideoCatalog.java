package com.framenote.espacios.application.port;

/** Lo que el servicio de espacios necesita saber o pedir al servicio de videos. */
public interface VideoCatalog {
    /** El envío a revisión exige al menos una versión reproducible. */
    boolean hasAvailableVersion(String projectId);

    /** Borra (lógicamente) los videos y versiones de un proyecto. */
    void removeProjectContent(String projectId);
}
