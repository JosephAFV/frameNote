package com.framenote.espacios.infrastructure.persistence;

import com.framenote.espacios.application.port.ProjectMemberStore;
import com.framenote.espacios.domain.ProjectMember;
import org.springframework.data.jpa.repository.JpaRepository;

/** Adaptador Spring Data del puerto ProjectMemberStore. */
public interface ProjectMemberRepository extends JpaRepository<ProjectMember, String>, ProjectMemberStore {
    java.util.Optional<ProjectMember> findByProjectIdAndAccountId(String projectId, String accountId);
    java.util.List<ProjectMember> findByProjectId(String projectId);
    java.util.List<ProjectMember> findByAccountId(String accountId);
}
