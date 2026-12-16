package com.framenote.application;

import com.framenote.application.Views.*;
import com.framenote.application.port.*;
import com.framenote.domain.*;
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
    private final AccountStore accounts;
    private final InvitationStore invitations;
    private final VideoVersionStore versions;
    private final AuditLogStore audit;
    private final NotificationService notifications;
    private final AccountService directory;
    private final EmailSender email;
    private final TransactionEvents transactions;
    private final ApplicationSettings settings;
    private final Clock clock;

    public ProjectService(WorkspaceService access, WorkspaceStore spaces, ProjectStore projects,
                          ProjectMemberStore members, MembershipStore memberships, AccountStore accounts,
                          InvitationStore invitations, VideoVersionStore versions, AuditLogStore audit,
                          NotificationService notifications, AccountService directory, EmailSender email,
                          TransactionEvents transactions, ApplicationSettings settings, Clock clock) {
        this.access = access;
        this.spaces = spaces;
        this.projects = projects;
        this.members = members;
        this.memberships = memberships;
        this.accounts = accounts;
        this.invitations = invitations;
        this.versions = versions;
        this.audit = audit;
        this.notifications = notifications;
        this.directory = directory;
        this.email = email;
        this.transactions = transactions;
        this.settings = settings;
        this.clock = clock;
    }

    public Project create(String workspaceId, String user, String name) {
        access.owner(workspaceId, user);
        Workspace workspace = spaces.lockById(workspaceId).orElseThrow(NotFoundException::new);
        String cleanName = BusinessRules.validName(name, "Nombre del proyecto");
        long active = projects.findByWorkspaceId(workspaceId).stream()
                .filter(p -> !List.of("ARCHIVED", "DELETED").contains(p.status))
                .count();
        if (active >= workspace.maxProjects)
            throw new RuleViolationException("Alcanzaste el límite de " + workspace.maxProjects
                    + " proyecto(s) activo(s) del plan " + workspace.currentPlan().displayName()
                    + ". Mejora tu plan o archiva un proyecto.");
        Project project = new Project();
        project.workspaceId = workspaceId;
        project.name = cleanName;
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
        String inviterName = directory.profile(actor).name();
        var existing = accounts.findByEmail(normalized);
        if (existing.isPresent()) {
            Account account = existing.get();
            if (members.findByProjectIdAndAccountId(projectId, account.id).isPresent())
                throw new RuleViolationException("Esa cuenta ya participa en el proyecto");
            addMember(project, account.id, role);
            notifications.notify(account.id, inviterName + " te agregó al proyecto «" + project.name + "» como " + roleLabel(role));
            String link = settings.appUrl() + "/#/projects/" + project.id;
            transactions.afterCommit(() -> email.send(account.email, "Te agregaron a «" + project.name + "» en FrameNote",
                    "Hola " + account.name + ",\n\n" + inviterName + " te agregó al proyecto «" + project.name
                            + "» como " + roleLabel(role) + ".\n\nÁbrelo aquí: " + link + "\n\n— FrameNote"));
            record(projectId, actor, "MEMBER_ADDED:" + account.email + ":" + role);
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
        transactions.afterCommit(() -> email.send(normalized, inviterName + " te invitó a revisar «" + project.name + "»",
                "Hola,\n\n" + inviterName + " te invitó a colaborar en el proyecto «" + project.name + "» de FrameNote como "
                        + roleLabel(role) + ".\n\nAcepta la invitación aquí (crea tu cuenta o entra con Google):\n\n"
                        + link + "\n\nEl enlace vence en " + days + " días.\n\n— FrameNote"));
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
        String name = directory.profile(user).name();
        if (invitation.invitedBy != null)
            notifications.notify(invitation.invitedBy, name + " aceptó la invitación a «" + project.name + "»");
        record(project.id, user, "INVITATION_ACCEPTED:" + invitation.email);
        return new ProjectAccess(project, access.role(project.id, user));
    }

    public ProjectMembers members(String projectId, String user) {
        access.project(projectId, user);
        List<ProjectMember> list = members.findByProjectId(projectId);
        Map<String, Account> people = directory.byId(list.stream().map(m -> m.accountId).toList());
        List<Member> result = new ArrayList<>();
        for (ProjectMember member : list) {
            Account account = people.get(member.accountId);
            result.add(new Member(member.accountId, account == null ? "Cuenta eliminada" : account.name,
                    account == null ? null : account.email, member.role));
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
        boolean hasVersion = !"IN_REVIEW".equals(next) || versions.existsAvailableInProject(projectId);
        BusinessRules.validProjectTransition(project.status, next, role, hasVersion);
        String previous = project.status;
        project.status = next;
        projects.save(project);
        String actorName = directory.profile(actor).name();
        String label = BusinessRules.PROJECT_STATE_LABELS.getOrDefault(next, next);
        for (ProjectMember member : members.findByProjectId(projectId))
            if (!member.accountId.equals(actor))
                notifications.notify(member.accountId, actorName + " cambió «" + project.name + "» a " + label);
        record(projectId, actor, "PROJECT_STATE:" + previous + "->" + next);
        return project;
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
