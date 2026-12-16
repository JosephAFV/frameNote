package com.framenote.pagos.application;

import com.framenote.pagos.application.port.WorkspacePlans.Usage;
import java.time.Instant;
import java.util.List;

/** Respuestas de los casos de uso (mismos campos JSON que usaba el monolito). */
public final class Views {
    private Views() {}

    public record PlanView(String id, String name, int priceCents, String price, String currency,
                           long maxStorageBytes, int maxActiveProjects, long maxFileBytes, int periodDays) {}

    public record PaymentView(String id, String plan, int amountCents, String currency, String provider,
                              String status, Instant createdAt, Instant completedAt) {}

    public record BillingOverview(String workspaceId, Usage usage, List<PlanView> plans,
                                  List<PaymentView> payments, String provider) {}

    public record CheckoutView(String paymentId, String approvalUrl, String provider) {}

    public record CaptureView(String paymentId, String status, String plan, Instant planExpiresAt, String message) {}
}
