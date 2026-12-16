package com.framenote.videos.infrastructure.remote;

import com.framenote.common.internal.InternalClient;
import com.framenote.videos.application.port.ProjectDirectory;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Adaptador HTTP del puerto {@link ProjectDirectory} sobre el servicio de espacios. */
@Component
public class HttpProjectDirectory implements ProjectDirectory {
    private final InternalClient client;

    public HttpProjectDirectory(InternalClient client) {
        this.client = client;
    }

    @Override
    public ProjectContext context(String projectId, String accountId) {
        return client.get("espacios", "/internal/projects/{id}/context?accountId={account}", ProjectContext.class,
                projectId, accountId);
    }

    @Override
    public void reserveStorage(String projectId, String accountId, long bytes) {
        client.send("espacios", "/internal/projects/{id}/storage/reserve",
                Map.of("accountId", accountId, "bytes", bytes), projectId);
    }

    @Override
    public void releaseStorage(String projectId, long bytes) {
        client.send("espacios", "/internal/projects/{id}/storage/release", Map.of("bytes", bytes), projectId);
    }

    @Override
    public void record(String projectId, String actorId, String action) {
        client.send("espacios", "/internal/projects/{id}/audit", Map.of("actorId", actorId, "action", action), projectId);
    }
}
