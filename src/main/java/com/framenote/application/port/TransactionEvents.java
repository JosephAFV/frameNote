package com.framenote.application.port;

/** Permite reaccionar al resultado de la transacción en curso sin conocer la tecnología que la gestiona. */
public interface TransactionEvents {
    /** Ejecuta la acción solo si la transacción se confirma (por ejemplo, enviar un correo). */
    void afterCommit(Runnable action);

    /** Ejecuta la acción si la transacción se revierte (por ejemplo, borrar un archivo ya escrito). */
    void afterRollback(Runnable action);
}
