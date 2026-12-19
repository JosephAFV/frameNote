package com.framenote.revisiones.infrastructure.remote;

import com.framenote.common.internal.InternalClient;
import com.framenote.revisiones.application.port.ReviewContext;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Adaptador HTTP del puerto {@link ReviewContext}: versiones en videos, integrantes y auditoría en espacios. */
@Component
public class HttpReviewContext implements ReviewContext {
    private final InternalClient client;

    public HttpReviewContext(InternalClient client) {
        this.client = client;
    }

    @Override
    public VersionInfo version(String versionId, String accountId) {
        return client.get("videos", "/internal/versions/{id}/context?accountId={account}", VersionInfo.class,
                versionId, accountId);
    }

    @Override
    public List<Member> members(String projectId, String accountId) {
        ProjectMembers project = client.get("espacios", "/internal/projects/{id}/context?accountId={account}",
                ProjectMembers.class, projectId, accountId);
        return project == null || project.members() == null ? List.of() : project.members();
    }

    @Override
    public void record(String projectId, String actorId, String action) {
        client.send("espacios", "/internal/projects/{id}/audit", Map.of("actorId", actorId, "action", action), projectId);
    }

    @Override
    public List<LatestVersion> latestVersions(String projectId) {
        List<LatestVersion> versions = client.get("videos", "/internal/projects/{id}/latest-versions",
                new org.springframework.core.ParameterizedTypeReference<List<LatestVersion>>() {}, projectId);
        return versions == null ? List.of() : versions;
    }

    record ProjectMembers(List<Member> members) {}
}
