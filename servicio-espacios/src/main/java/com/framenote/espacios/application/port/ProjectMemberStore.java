package com.framenote.espacios.application.port;

import com.framenote.espacios.domain.ProjectMember;
import java.util.List;
import java.util.Optional;

public interface ProjectMemberStore {
    Optional<ProjectMember> findById(String id);
    Optional<ProjectMember> findByProjectIdAndAccountId(String projectId, String accountId);
    List<ProjectMember> findByProjectId(String projectId);
    List<ProjectMember> findByAccountId(String accountId);
    <S extends ProjectMember> S save(S entity);
    void delete(ProjectMember entity);
}
