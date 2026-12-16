package com.framenote.identidad.application.port;

/** Crea el espacio personal de una cuenta nueva (lo implementa el servicio de espacios). */
public interface WorkspaceProvisioner {
    void createPersonalWorkspace(String accountId, String accountName);
}
