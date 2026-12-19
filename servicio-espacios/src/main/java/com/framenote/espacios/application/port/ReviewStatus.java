package com.framenote.espacios.application.port;

/** Lo que espacios necesita del servicio de revisiones: cuántas observaciones siguen abiertas. */
public interface ReviewStatus {
    /** Observaciones pendientes, reabiertas o en curso en la última versión de cada video del proyecto. */
    int unresolved(String projectId);
}
