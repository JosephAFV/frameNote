package com.framenote.espacios.application;

import com.framenote.espacios.application.Views.MemberRole;
import com.framenote.espacios.application.Views.OwnerWorkspace;
import com.framenote.espacios.application.Views.ProjectAccess;
import com.framenote.espacios.application.Views.ProjectContext;
import com.framenote.espacios.application.Views.WorkspaceAccess;
import com.framenote.espacios.application.Views.WorkspaceUsage;
import com.framenote.espacios.application.port.*;
import com.framenote.espacios.domain.*;
import com.framenote.common.domain.*;
import java.util.List;

/** Política de acceso: pertenencia a espacios, a proyectos y roles. */
public class WorkspaceService {
    private final WorkspaceStore workspaces;
    private final MembershipStore memberships;
    private final ProjectStore projects;
    private final ProjectMemberStore projectMembers;

    public WorkspaceService(WorkspaceStore workspaces, MembershipStore memberships, ProjectStore projects,
                            ProjectMemberStore projectMembers) {
        this.workspaces = workspaces;
        this.memberships = memberships;
        this.projects = projects;
        this.projectMembers = projectMembers;
    }

    public Workspace workspace(String id, String user) {
        Workspace workspace = workspaces.findById(id).orElseThrow(NotFoundException::new);
        memberships.findByWorkspaceIdAndAccountId(id, user)
                .orElseThrow(() -> new ForbiddenException("No perteneces a este espacio"));
        return workspace;
    }

    public Workspace owner(String workspaceId, String user) {
        Workspace workspace = workspace(workspaceId, user);
        if (!workspace.ownerId.equals(user)) throw new ForbiddenException("Solo el propietario puede hacerlo");
        return workspace;
    }

    public Project project(String projectId, String user) {
        Project project = projects.findById(projectId).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(project.status)) throw new NotFoundException();
        workspace(project.workspaceId, user);
        if (projectMembers.findByProjectIdAndAccountId(projectId, user).isEmpty())
            throw new ForbiddenException("Sin acceso al proyecto");
        return project;
    }

    public boolean isProjectMember(String projectId, String user) {
        return projectMembers.findByProjectIdAndAccountId(projectId, user).isPresent();
    }

    /** Bloquea el espacio del proyecto y relee su estado para decidir con datos actuales. */
    public Project lockProject(String projectId, String user) {
        Project project = project(projectId, user);
        workspaces.lockById(project.workspaceId).orElseThrow(NotFoundException::new);
        project.status = projects.findStatusById(projectId).orElseThrow(NotFoundException::new);
        if ("DELETED".equals(project.status)) throw new NotFoundException();
        return project;
    }

    public ProjectMember allowProject(String projectId, String user, String... roles) {
        project(projectId, user);
        ProjectMember member = projectMembers.findByProjectIdAndAccountId(projectId, user)
                .orElseThrow(() -> new ForbiddenException("Sin acceso al proyecto"));
        if (!List.of(roles).contains(member.role)) throw new ForbiddenException("Tu rol no permite esta acción");
        return member;
    }

    public String role(String projectId, String user) {
        return projectMembers.findByProjectIdAndAccountId(projectId, user)
                .map(member -> member.role)
                .orElseThrow(() -> new ForbiddenException("Sin acceso al proyecto"));
    }

    public List<WorkspaceAccess> accessibleWorkspaces(String user) {
        return memberships.findByAccountId(user).stream()
                .map(member -> workspaces.findById(member.workspaceId)
                        .map(space -> new WorkspaceAccess(space.id, space.name, member.role))
                        .orElse(null))
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    public WorkspaceUsage usage(String workspaceId, String user) {
        return usageOf(workspace(workspaceId, user));
    }

    static WorkspaceUsage usageOf(Workspace workspace) {
        Plan plan = workspace.currentPlan();
        return new WorkspaceUsage(plan.name(), plan.displayName(), workspace.planExpiresAt, workspace.usedBytes,
                workspace.maxBytes, workspace.maxProjects, plan.maxFileBytes());
    }

    public ProjectAccess projectAccess(String projectId, String user) {
        Project project = project(projectId, user);
        return new ProjectAccess(project, role(projectId, user));
    }

    /** Garantiza que la cuenta pueda abrir el espacio al que pertenece el proyecto. */
    void ensureWorkspaceMembership(String workspaceId, String accountId) {
        if (memberships.findByWorkspaceIdAndAccountId(workspaceId, accountId).isEmpty()) {
            Membership membership = new Membership();
            membership.workspaceId = workspaceId;
            membership.accountId = accountId;
            membership.role = "MEMBER";
            memberships.save(membership);
        }
    }

    List<ProjectMember> members(String projectId) {
        return projectMembers.findByProjectId(projectId);
    }

    /** Crea el espacio personal de una cuenta nueva. Repetir la llamada no crea otro. */
    public WorkspaceAccess createPersonalWorkspace(String ownerId, String ownerName) {
        if (ownerId == null || ownerId.isBlank()) throw new RuleViolationException("Cuenta requerida");
        for (Workspace existing : workspaces.findByOwnerId(ownerId))
            return new WorkspaceAccess(existing.id, existing.name, "OWNER");
        Workspace workspace = new Workspace();
        workspace.name = "Espacio de " + BusinessRules.validName(ownerName, "Nombre");
        workspace.ownerId = ownerId;
        workspace.applyPlan(Plan.FREE, null);
        workspaces.save(workspace);
        Membership membership = new Membership();
        membership.accountId = ownerId;
        membership.workspaceId = workspace.id;
        membership.role = "OWNER";
        memberships.save(membership);
        return new WorkspaceAccess(workspace.id, workspace.name, "OWNER");
    }

    /** Permisos de la cuenta sobre el proyecto, para videos y revisiones. Falla con 403/404 si no tiene acceso. */
    public ProjectContext projectContext(String projectId, String user) {
        Project project = project(projectId, user);
        List<MemberRole> members = projectMembers.findByProjectId(projectId).stream()
                .map(m -> new MemberRole(m.accountId, m.role))
                .toList();
        return new ProjectContext(project.id, project.workspaceId, project.name, project.status,
                BusinessRules.isEditable(project.status), role(projectId, user), members);
    }

    /** Espacio de un propietario, para la página de facturación. */
    public OwnerWorkspace ownerWorkspace(String workspaceId, String user) {
        Workspace workspace = owner(workspaceId, user);
        return new OwnerWorkspace(workspace.id, workspace.name, workspace.ownerId, usageOf(workspace));
    }

    /** Determina el plan vigente del espacio/proyecto para decidir monetización por anuncios. */
    public Plan effectivePlan(String accountId, String workspaceId, String projectId) {
        if (projectId != null && !projectId.isBlank()) {
            Project p = project(projectId, accountId);
            Workspace ws = workspaces.findById(p.workspaceId).orElseThrow(NotFoundException::new);
            return ws.currentPlan();
        }
        if (workspaceId != null && !workspaceId.isBlank()) {
            return workspace(workspaceId, accountId).currentPlan();
        }
        Plan best = Plan.FREE;
        for (Membership m : memberships.findByAccountId(accountId)) {
            Plan candidate = workspaces.findById(m.workspaceId).map(Workspace::currentPlan).orElse(Plan.FREE);
            if (candidate.ordinal() > best.ordinal()) {
                best = candidate;
            }
        }
        return best;
    }
}
