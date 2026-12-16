package com.framenote.espacios.infrastructure.persistence;

import com.framenote.espacios.application.port.WorkspaceStore;
import com.framenote.espacios.domain.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Adaptador Spring Data del puerto WorkspaceStore. */
public interface WorkspaceRepository extends JpaRepository<Workspace, String>, WorkspaceStore {
    java.util.List<Workspace> findByOwnerId(String ownerId);
    java.util.List<Workspace> findByPlanNotAndPlanExpiresAtBefore(String plan, java.time.Instant moment);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Workspace w where w.id = :id")
    java.util.Optional<Workspace> lockById(@Param("id") String id);
}
