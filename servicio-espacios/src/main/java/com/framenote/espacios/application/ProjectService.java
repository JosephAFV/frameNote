package com.framenote.espacios.application;

import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.AccountDirectory.AccountSummary;
import com.framenote.common.internal.Notifier;
import com.framenote.espacios.application.Views.*;
import com.framenote.espacios.application.port.*;
import com.framenote.espacios.domain.*;
import com.framenote.common.domain.*;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Proyectos, integrantes, invitaciones y flujo de estados. */
public class ProjectService {
    private final WorkspaceService access;
    private final WorkspaceStore spaces;
    private final ProjectStore projects;
    private final ProjectMemberStore members;
    private final MembershipStore memberships;
    private final InvitationStore invitations;
    private final VideoCatalog videos;
    private final ReviewStatus reviews;
    private final AuditLogStore audit;
    private final Notifier notifications;
    private final AccountDirectory directory;
    private final ApplicationSettings settings;
    private final Clock clock;

    public ProjectService(WorkspaceService access, WorkspaceStore spaces, ProjectStore projects,
                          ProjectMemberStore members, MembershipStore memberships, InvitationStore invitations,
                          VideoCatalog videos, ReviewStatus reviews, AuditLogStore audit, Notifier notifications,
                          AccountDirectory directory, ApplicationSettings settings, Clock clock) {
        this.access = access;
        this.spaces = spaces;
        this.projects = projects;
        this.members = members;
        this.memberships = memberships;
        this.invitations = invitations;
        this.videos = videos;
        this.reviews = reviews;
        this.audit = audit;
        this.notifications = notifications;
        this.directory = directory;
        this.settings = settings;
        this.clock = clock;
    }

    public Project create(String workspaceId, String user, String name) {
        return create(workspaceId, user, new ProjectDetails(name, null, null, null));
    }

    public Project create(String workspaceId, String user, ProjectDetails details) {
        access.owner(workspaceId, user);
        Workspace workspace = spaces.lockById(workspaceId).orElseThrow(NotFoundException::new);
        long active = projects.findByWorkspaceId(workspaceId).stream()
                .filter(p -> !List.of("ARCHIVED", "DELETED").contains(p.status))
                .count();
        if (active >= workspace.maxProjects)
            throw new RuleViolationException("Alcanzaste el límite de " + workspace.maxProjects
                    + " proyecto(s) activo(s) del plan " + workspace.currentPlan().displayName()
                    + ". Mejora tu plan o archiva un proyecto.");
        Project project = new Project();
        project.workspaceId = workspaceId;
        project.describe(details.name(), details.client(), details.description(), details.dueDate(), today());
        project.status = "DRAFT";
        projects.save(project);
        ProjectMember owner = new ProjectMember();
        owner.projectId = project.id;
        owner.accountId = user;
        owner.role = "OWNER";
        members.save(owner);
        record(project.id, user, "PROJECT_CREATED");
        return project;
    }

    /** Edita nombre, cliente, descripción y fecha de entrega. Solo el propietario; no en proyectos archivados. */
    public Project updateDetails(String projectId, String actor, ProjectDetails details) {
        access.allowProject(projectId, actor, "OWNER");
        Project project = access.lockProject(projectId, actor);
        if ("ARCHIVED".equals(project.status)) throw new RuleViolationException("Un proyecto archivado no se puede editar");
        java.time.LocalDate previousDue = project.dueDate;
        project.describe(details.name(), details.client(), details.description(), details.dueDate(), today());
        projects.save(project);
        if (!java.util.Objects.equals(previousDue, project.dueDate)) {
            String when = project.dueDate == null ? "sin fecha" : project.dueDate.toString();
            List<String> others = members.findByProjectId(projectId).stream()
                    .map(m -> m.accountId).filter(id -> !id.equals(actor)).toList();
            notifications.notify(others, "La entrega de «" + project.name + "» ahora es " + when, "/projects/" + project.id);
            record(projectId, actor, "PROJECT_DUE:" + when);
        } else record(projectId, actor, "PROJECT_UPDATED");
        return project;
    }

    /** Todos los proyectos en los que participa la cuenta, de cualquier espacio, para el panel principal. */
    public List<ProjectCard> dashboard(String user) {
        java.time.LocalDate today = today();
        Map<String, String> spaceNames = new java.util.HashMap<>();
        List<ProjectCard> cards = new ArrayList<>();
        for (ProjectMember membership : members.findByAccountId(user)) {
            Project project = projects.findById(membership.projectId).orElse(null);
            if (project == null || "DELETED".equals(project.status)) continue;
            String spaceName = spaceNames.computeIfAbsent(project.workspaceId,
                    id -> spaces.findById(id).map(w -> w.name).orElse("Espacio"));
            cards.add(new ProjectCard(project, membership.role, spaceName, project.overdue(today)));
        }
        cards.sort(java.util.Comparator
                .comparing((ProjectCard c) -> c.project().dueDate == null ? java.time.LocalDate.MAX : c.project().dueDate)
                .thenComparing(c -> c.project().createdAt, java.util.Comparator.reverseOrder()));
        return cards;
    }

    public List<Project> list(String workspaceId, String user) {
        access.workspace(workspaceId, user);
        return projects.findByWorkspaceId(workspaceId).stream()
                .filter(p -> !"DELETED".equals(p.status) && access.isProjectMember(p.id, user))
                .toList();
    }

    /** Agrega una cuenta existente o envía una invitación por correo si la persona aún no está registrada. */
    public MemberInvitation inviteMember(String projectId, String actor, String rawEmail, String role) {
        access.allowProject(projectId, actor, "OWNER");
        Project project = access.lockProject(projectId, actor);
        BusinessRules.requireEditable(project.status);
        if (!BusinessRules.COLLABORATOR_ROLES.contains(role)) throw new RuleViolationException("Rol no permitido");
        String normalized = BusinessRules.normalizeEmail(rawEmail);
        String inviterName = directory.name(actor);
        var existing = directory.byEmail(normalized);
        if (existing.isPresent()) {
            AccountSummary account = existing.get();
            if (members.findByProjectIdAndAccountId(projectId, account.id()).isPresent())
                throw new RuleViolationException("Esa cuenta ya participa en el proyecto");
            addMember(project, account.id(), role);
            notifications.notify(account.id(), inviterName + " te agregó al proyecto «" + project.name + "» como " + roleLabel(role),
                    "/projects/" + project.id);
            String link = settings.appUrl() + "/#/projects/" + project.id;
            notifications.email(account.email(), "Te agregaron a «" + project.name + "» en FrameNote",
                    "Hola " + account.name() + ",\n\n" + inviterName + " te agregó al proyecto «" + project.name
                            + "» como " + roleLabel(role) + ".\n\nÁbrelo aquí: " + link + "\n\n— FrameNote");
            record(projectId, actor, "MEMBER_ADDED:" + account.email() + ":" + role);
            return new MemberInvitation(false, "Integrante agregado. Ya puede ver el proyecto.");
        }
        for (Invitation pending : invitations.findByProjectIdAndRevokedFalseAndAcceptedAtIsNull(projectId))
            if (normalized.equals(pending.email)) {
                pending.revoked = true;
                invitations.save(pending);
            }
        String raw = SecureTokens.generate();
        Invitation invitation = new Invitation();
        invitation.projectId = projectId;
        invitation.email = normalized;
        invitation.invitedBy = actor;
        invitation.role = role;
        invitation.tokenHash = SecureTokens.hash(raw);
        invitation.expiresAt = clock.instant().plus(settings.invitationTtl());
        invitations.save(invitation);
        String link = settings.appUrl() + "/#/invite?token=" + raw;
        long days = settings.invitationTtl().toDays();
        notifications.email(normalized, inviterName + " te invitó a revisar «" + project.name + "»",
                "Hola,\n\n" + inviterName + " te invitó a colaborar en el proyecto «" + project.name + "» de FrameNote como "
                        + roleLabel(role) + ".\n\nAcepta la invitación aquí (crea tu cuenta o entra con Google):\n\n"
                        + link + "\n\nEl enlace vence en " + days + " días.\n\n— FrameNote");
        record(projectId, actor, "INVITATION_SENT:" + normalized + ":" + role);
        return new MemberInvitation(true, "Enviamos una invitación a " + normalized + ".");
    }

    /** Acepta una invitación con la cuenta autenticada. */
    public ProjectAccess acceptInvitation(String rawToken, String user) {
        if (rawToken == null || rawToken.isBlank()) throw new AuthenticationFailedException("Invitación inválida");
        Invitation invitation = invitations.findByTokenHash(SecureTokens.hash(rawToken))
                .orElseThrow(() -> new AuthenticationFailedException("Invitación inválida"));
        if (!invitation.usable(clock.instant())) throw new AuthenticationFailedException("La invitación venció o fue revocada");
        Project project = projects.findById(invitation.projectId).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(project.status)) throw new NotFoundException("El proyecto ya no existe");
        spaces.lockById(project.workspaceId);
        if (members.findByProjectIdAndAccountId(project.id, user).isEmpty()) addMember(project, user, invitation.role);
        invitation.acceptedAt = clock.instant();
        invitations.save(invitation);
        String name = directory.name(user);
        if (invitation.invitedBy != null)
            notifications.notify(invitation.invitedBy, name + " aceptó la invitación a «" + project.name + "»",
                    "/projects/" + project.id);
        record(project.id, user, "INVITATION_ACCEPTED:" + invitation.email);
        return new ProjectAccess(project, access.role(project.id, user));
    }

    public ProjectMembers members(String projectId, String user) {
        access.project(projectId, user);
        List<ProjectMember> list = members.findByProjectId(projectId);
        Map<String, AccountSummary> people = directory.byIds(list.stream().map(m -> m.accountId).toList());
        List<Member> result = new ArrayList<>();
        for (ProjectMember member : list) {
            AccountSummary account = people.get(member.accountId);
            result.add(new Member(member.accountId, account == null ? "Cuenta eliminada" : account.name(),
                    account == null ? null : account.email(), member.role));
        }
        boolean owner = "OWNER".equals(access.role(projectId, user));
        Instant now = clock.instant();
        List<PendingInvitation> pending = owner
                ? invitations.findByProjectIdAndRevokedFalseAndAcceptedAtIsNull(projectId).stream()
                    .filter(i -> i.usable(now))
                    .map(i -> new PendingInvitation(i.id, i.email, i.role, i.expiresAt))
                    .toList()
                : List.of();
        return new ProjectMembers(result, pending);
    }

    public void revokeMember(String projectId, String actor, String accountId) {
        access.allowProject(projectId, actor, "OWNER");
        Project project = access.lockProject(projectId, actor);
        ProjectMember member = members.findByProjectIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new NotFoundException("Esa cuenta no participa en el proyecto"));
        if ("OWNER".equals(member.role)) throw new RuleViolationException("No puedes quitar al propietario");
        members.delete(member);
        boolean stillInWorkspace = members.findByAccountId(accountId).stream()
                .map(m -> projects.findById(m.projectId).orElse(null))
                .anyMatch(p -> p != null && p.workspaceId.equals(project.workspaceId) && !p.id.equals(projectId));
        if (!stillInWorkspace)
            memberships.findByWorkspaceIdAndAccountId(project.workspaceId, accountId)
                    .filter(m -> !"OWNER".equals(m.role))
                    .ifPresent(memberships::delete);
        notifications.notify(accountId, "Ya no tienes acceso al proyecto «" + project.name + "»");
        record(projectId, actor, "MEMBER_REVOKED:" + accountId);
    }

    public void revokeInvitation(String projectId, String actor, String invitationId) {
        access.allowProject(projectId, actor, "OWNER");
        Invitation invitation = invitations.findById(invitationId)
                .filter(i -> i.projectId.equals(projectId))
                .orElseThrow(NotFoundException::new);
        invitation.revoked = true;
        invitations.save(invitation);
        record(projectId, actor, "INVITATION_REVOKED:" + invitation.email);
    }

    public Project changeState(String projectId, String actor, String next) {
        Project project = access.lockProject(projectId, actor);
        String role = access.role(projectId, actor);
        boolean hasVersion = !"IN_REVIEW".equals(next) || videos.hasAvailableVersion(projectId);
        BusinessRules.validProjectTransition(project.status, next, role, hasVersion);
        if ("APPROVED".equals(next) && "IN_REVIEW".equals(project.status)) BusinessRules.validApproval(reviews.unresolved(projectId));
        String previous = project.status;
        project.status = next;
        projects.save(project);
        String actorName = directory.name(actor);
        String label = BusinessRules.PROJECT_STATE_LABELS.getOrDefault(next, next);
        List<String> others = members.findByProjectId(projectId).stream()
                .map(m -> m.accountId).filter(id -> !id.equals(actor)).toList();
        notifications.notify(others, actorName + " cambió «" + project.name + "» a " + label, "/projects/" + project.id);
        record(projectId, actor, "PROJECT_STATE:" + previous + "->" + next);
        return project;
    }

    private java.time.LocalDate today() {
        return java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC);
    }

    private void addMember(Project project, String accountId, String role) {
        access.ensureWorkspaceMembership(project.workspaceId, accountId);
        ProjectMember member = new ProjectMember();
        member.projectId = project.id;
        member.accountId = accountId;
        member.role = role;
        members.save(member);
    }

    private void record(String projectId, String actor, String action) {
        AuditLog log = new AuditLog();
        log.projectId = projectId;
        log.actorId = actor;
        log.action = action;
        audit.save(log);
    }

    private static String roleLabel(String role) {
        return switch (role) {
            case "EDITOR" -> "editor";
            case "REVIEWER" -> "revisor";
            default -> role.toLowerCase();
        };
    }
}
