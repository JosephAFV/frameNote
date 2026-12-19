package com.framenote.espacios.infrastructure.remote;

import com.framenote.common.internal.InternalClient;
import com.framenote.espacios.application.port.ReviewStatus;
import org.springframework.stereotype.Component;

/** Adaptador HTTP del puerto {@link ReviewStatus} sobre el servicio de revisiones. */
@Component
public class HttpReviewStatus implements ReviewStatus {
    private final InternalClient client;

    public HttpReviewStatus(InternalClient client) {
        this.client = client;
    }

    @Override
    public int unresolved(String projectId) {
        Summary summary = client.get("revisiones", "/internal/projects/{id}/review-summary", Summary.class, projectId);
        return summary == null ? 0 : summary.open() + summary.inProgress();
    }

    record Summary(int open, int inProgress) {}
}
