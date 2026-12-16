package com.framenote.espacios.application.port;

import com.framenote.espacios.domain.Workspace;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WorkspaceStore {
    Optional<Workspace> findById(String id);
    List<Workspace> findByOwnerId(String ownerId);
    /** Lee el espacio con bloqueo de escritura para serializar decisiones de cuota. */
    Optional<Workspace> lockById(String id);
    List<Workspace> findByPlanNotAndPlanExpiresAtBefore(String plan, Instant moment);
    <S extends Workspace> S save(S entity);
}
