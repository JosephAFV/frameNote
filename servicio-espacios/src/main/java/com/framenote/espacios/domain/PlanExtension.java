package com.framenote.espacios.domain;

import java.time.Instant;

/**
 * Registro de un pago ya aplicado al plan. Su id es el id del pago: si el servicio de pagos repite la
 * petición (reintento tras un fallo de red), el periodo no se suma dos veces.
 */
public class PlanExtension {
    public String id;
    public String workspaceId;
    public String plan;
    public Instant appliedAt = Instant.now();

    public PlanExtension() {}
}
