package com.framenote.identidad.infrastructure.remote;

import com.framenote.common.internal.InternalClient;
import com.framenote.identidad.application.port.InvitationAcceptor;
import com.framenote.identidad.application.port.WorkspaceProvisioner;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Adaptador de los puertos que dependen del servicio de espacios. */
@Component
public class HttpEspacios implements WorkspaceProvisioner, InvitationAcceptor {
    private final InternalClient client;

    public HttpEspacios(InternalClient client) {
        this.client = client;
    }

    @Override
    public void createPersonalWorkspace(String accountId, String accountName) {
        client.send("espacios", "/internal/workspaces", Map.of("ownerId", accountId, "ownerName", accountName));
    }

    @Override
    public String accept(String invitationToken, String accountId) {
        Accepted accepted = client.post("espacios", "/internal/invitations/accept",
                Map.of("token", invitationToken, "accountId", accountId), Accepted.class);
        return accepted.projectId();
    }

    record Accepted(String projectId) {}
}
