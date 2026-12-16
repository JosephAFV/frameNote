package com.framenote.pagos.domain;

import java.time.Instant;

/** Pago de un periodo de un plan. El estado lo confirma la pasarela, nunca el navegador. */
public class Payment {
    public static final String CREATED = "CREATED";
    /** Cobro capturado en la pasarela; falta que el servicio de espacios active el plan. */
    public static final String CAPTURED = "CAPTURED";
    public static final String COMPLETED = "COMPLETED";
    public static final String FAILED = "FAILED";
    public static final String CANCELLED = "CANCELLED";

    public String id = java.util.UUID.randomUUID().toString();
    public String workspaceId;
    public String accountId;
    public String plan;
    public int amountCents;
    public String currency;
    public String provider;
    public String providerOrderId;
    public String status;
    public Instant createdAt = Instant.now();
    public Instant completedAt;

    public Payment() {}
}
