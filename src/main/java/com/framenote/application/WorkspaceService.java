package com.framenote.application;

import com.framenote.application.Views.ProjectAccess;
import com.framenote.application.Views.WorkspaceAccess;
import com.framenote.application.Views.WorkspaceUsage;
import com.framenote.application.port.*;
import com.framenote.domain.*;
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
}
