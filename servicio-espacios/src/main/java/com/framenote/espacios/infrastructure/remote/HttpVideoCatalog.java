package com.framenote.espacios.infrastructure.remote;

import com.framenote.common.internal.InternalClient;
import com.framenote.espacios.application.port.VideoCatalog;
import org.springframework.stereotype.Component;

/** Adaptador HTTP del puerto {@link VideoCatalog} sobre el servicio de videos. */
@Component
public class HttpVideoCatalog implements VideoCatalog {
    private final InternalClient client;

    public HttpVideoCatalog(InternalClient client) {
        this.client = client;
    }

    @Override
    public boolean hasAvailableVersion(String projectId) {
        Availability result = client.get("videos", "/internal/projects/{id}/available-version", Availability.class, projectId);
        return result != null && result.available();
    }

    @Override
    public void removeProjectContent(String projectId) {
        client.send("videos", "/internal/projects/{id}/remove-content", null, projectId);
    }

    record Availability(boolean available) {}
}
