package com.framenote.infrastructure.persistence;

import com.framenote.application.port.ProjectStore;
import com.framenote.domain.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Adaptador Spring Data del puerto ProjectStore. */
public interface ProjectRepository extends JpaRepository<Project, String>, ProjectStore {
    @Query("select p.status from Project p where p.id = ?1")
    java.util.Optional<String> findStatusById(String id);
    boolean existsByIdAndStatus(String id, String status);
    java.util.List<Project> findByWorkspaceId(String workspaceId);
    long countByWorkspaceIdAndStatusNot(String workspaceId, String status);
}
