package com.framenote.espacios.application;

import com.framenote.espacios.domain.Project;
import java.time.Instant;
import java.util.List;

/** Respuestas de los casos de uso. Son datos planos: la capa api las serializa sin conocer el dominio. */
public final class Views {
    private Views() {}

    public record WorkspaceAccess(String id, String name, String role) {}

    public record WorkspaceUsage(String plan, String planName, Instant planExpiresAt, long usedBytes,
                                 long maxBytes, int maxProjects, long maxFileBytes) {}

    public record ProjectAccess(Project project, String role) {}

    /** Datos editables de un proyecto. */
    public record ProjectDetails(String name, String client, String description, java.time.LocalDate dueDate) {}

    /** Proyecto en el panel principal: rol de la cuenta, espacio y si está vencido. */
    public record ProjectCard(Project project, String role, String workspaceName, boolean overdue) {}

    public record Member(String accountId, String name, String email, String role) {}

    public record PendingInvitation(String id, String email, String role, Instant expiresAt) {}

    public record ProjectMembers(List<Member> members, List<PendingInvitation> invitations) {}

    /** @param invited true si se envió una invitación por correo en lugar de agregar una cuenta existente */
    public record MemberInvitation(boolean invited, String message) {}

    public record AuditEntry(String id, String actorId, String actorName, String action, Instant createdAt) {}

    // ---- Vistas para los demás microservicios ----

    public record MemberRole(String accountId, String role) {}

    /** Lo que videos y revisiones necesitan para decidir permisos sobre un proyecto. */
    public record ProjectContext(String projectId, String workspaceId, String name, String status, boolean editable,
                                 String role, List<MemberRole> members) {}

    /** Espacio visto por su propietario (facturación). */
    public record OwnerWorkspace(String id, String name, String ownerId, WorkspaceUsage usage) {}

    public record PlanState(String workspaceId, String plan, Instant planExpiresAt) {}
}
