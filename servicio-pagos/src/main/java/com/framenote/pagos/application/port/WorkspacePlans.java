package com.framenote.pagos.application.port;

import java.time.Instant;

/** Lo que pagos necesita del servicio de espacios: quién es el propietario y activar el plan pagado. */
public interface WorkspacePlans {
    /** El espacio visto por su propietario. Lanza 403/404 si la cuenta no es la propietaria. */
    OwnerWorkspace owner(String workspaceId, String accountId);

    /** Suma un periodo del plan. Idempotente por paymentId. */
    PlanState extend(String workspaceId, String plan, String paymentId);

    record Usage(String plan, String planName, Instant planExpiresAt, long usedBytes, long maxBytes,
                 int maxProjects, long maxFileBytes) {}

    record OwnerWorkspace(String id, String name, String ownerId, Usage usage) {}

    record PlanState(String workspaceId, String plan, Instant planExpiresAt) {}
}
