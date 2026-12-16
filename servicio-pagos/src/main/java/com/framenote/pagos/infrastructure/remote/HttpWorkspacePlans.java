package com.framenote.pagos.infrastructure.remote;

import com.framenote.common.internal.InternalClient;
import com.framenote.pagos.application.port.WorkspacePlans;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Adaptador HTTP del puerto {@link WorkspacePlans} sobre el servicio de espacios. */
@Component
public class HttpWorkspacePlans implements WorkspacePlans {
    private final InternalClient client;

    public HttpWorkspacePlans(InternalClient client) {
        this.client = client;
    }

    @Override
    public OwnerWorkspace owner(String workspaceId, String accountId) {
        return client.get("espacios", "/internal/workspaces/{id}/owner?accountId={account}", OwnerWorkspace.class,
                workspaceId, accountId);
    }

    @Override
    public PlanState extend(String workspaceId, String plan, String paymentId) {
        return client.post("espacios", "/internal/workspaces/{id}/plan", Map.of("plan", plan, "paymentId", paymentId),
                PlanState.class, workspaceId);
    }
}
