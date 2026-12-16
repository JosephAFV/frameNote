package com.framenote.application;

import com.framenote.domain.Project;
import java.time.Instant;
import java.util.List;

/** Respuestas de los casos de uso. Son datos planos: la capa api las serializa sin conocer el dominio. */
public final class Views {
    private Views() {}

    public record Session(String accessToken, Instant accessExpiresAt, String refreshToken,
                          Instant refreshExpiresAt, String accountId) {}

    public record Profile(String id, String email, String name, boolean hasPassword, boolean googleLinked,
                          Instant createdAt) {}

    public record WorkspaceAccess(String id, String name, String role) {}

    public record WorkspaceUsage(String plan, String planName, Instant planExpiresAt, long usedBytes,
                                 long maxBytes, int maxProjects, long maxFileBytes) {}

    public record ProjectAccess(Project project, String role) {}

    public record Member(String accountId, String name, String email, String role) {}

    public record PendingInvitation(String id, String email, String role, Instant expiresAt) {}

    public record ProjectMembers(List<Member> members, List<PendingInvitation> invitations) {}

    /** @param invited true si se envió una invitación por correo en lugar de agregar una cuenta existente */
    public record MemberInvitation(boolean invited, String message) {}

    public record AnnotationView(String id, String versionId, String authorId, String authorName, long timestampMs,
                                 Double x, Double y, String text, String geometryJson, String status,
                                 Instant createdAt) {}

    public record CommentView(String id, String annotationId, String authorId, String authorName, String text,
                              Instant createdAt) {}

    public record AuditEntry(String id, String actorId, String actorName, String action, Instant createdAt) {}

    public record MediaLink(String url, Instant expiresAt) {}

    public record PlanView(String id, String name, int priceCents, String price, String currency,
                           long maxStorageBytes, int maxActiveProjects, long maxFileBytes, int periodDays) {}

    public record PaymentView(String id, String plan, int amountCents, String currency, String provider,
                              String status, Instant createdAt, Instant completedAt) {}

    public record BillingOverview(String workspaceId, WorkspaceUsage usage, List<PlanView> plans,
                                  List<PaymentView> payments, String provider) {}

    public record CheckoutView(String paymentId, String approvalUrl, String provider) {}

    public record CaptureView(String paymentId, String status, String plan, Instant planExpiresAt, String message) {}

    public record NotificationView(String id, String message, boolean read, Instant createdAt) {}
}
