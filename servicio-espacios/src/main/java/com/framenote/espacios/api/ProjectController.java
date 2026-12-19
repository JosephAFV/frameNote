package com.framenote.espacios.api;

import com.framenote.common.security.GatewayHeaders;
import com.framenote.espacios.application.*;
import com.framenote.espacios.application.Views.*;
import com.framenote.espacios.domain.Project;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ProjectController {
    private final WorkspaceService workspaces;
    private final ProjectService projects;
    private final ContentDeletionService deletion;
    private final AuditService audit;

    public ProjectController(WorkspaceService workspaces, ProjectService projects, ContentDeletionService deletion,
                             AuditService audit) {
        this.workspaces = workspaces;
        this.projects = projects;
        this.deletion = deletion;
        this.audit = audit;
    }

    public record MemberRequest(String email, String role) {}
    public record StateRequest(String state) {}
    public record DetailsRequest(String name, String client, String description, java.time.LocalDate dueDate) {}
    public record InvitationRequest(String token) {}

    @PatchMapping("/projects/{pid}")
    public Project details(@PathVariable String pid, @RequestBody DetailsRequest r,
                           @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        return projects.updateDetails(pid, actorId, new ProjectDetails(r.name(), r.client(), r.description(), r.dueDate()));
    }

    @GetMapping("/projects/{pid}/access")
    public ProjectAccess access(@PathVariable String pid,
                                @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        return workspaces.projectAccess(pid, actorId);
    }

    @PatchMapping("/projects/{pid}/status")
    public Project state(@PathVariable String pid, @RequestBody StateRequest r,
                         @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        return projects.changeState(pid, actorId, r.state());
    }

    @GetMapping("/projects/{pid}/members")
    public ProjectMembers members(@PathVariable String pid,
                                  @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        return projects.members(pid, actorId);
    }

    @PostMapping("/projects/{pid}/members")
    public MemberInvitation invite(@PathVariable String pid, @RequestBody MemberRequest r,
                                   @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        return projects.inviteMember(pid, actorId, r.email(), r.role());
    }

    @DeleteMapping("/projects/{pid}/members/{accountId}")
    public Map<String, Boolean> revoke(@PathVariable String pid, @PathVariable String accountId,
                                       @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        projects.revokeMember(pid, actorId, accountId);
        return Map.of("revoked", true);
    }

    @DeleteMapping("/projects/{pid}/invitations/{invitationId}")
    public Map<String, Boolean> revokeInvitation(@PathVariable String pid, @PathVariable String invitationId,
                                                 @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        projects.revokeInvitation(pid, actorId, invitationId);
        return Map.of("revoked", true);
    }

    @PostMapping("/invitations/accept")
    public ProjectAccess accept(@RequestBody InvitationRequest r,
                                @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        return projects.acceptInvitation(r.token(), actorId);
    }

    @DeleteMapping("/projects/{pid}")
    public Map<String, Boolean> delete(@PathVariable String pid,
                                       @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        deletion.deleteProject(pid, actorId);
        return Map.of("deleted", true);
    }

    @GetMapping("/projects/{pid}/audit")
    public List<AuditEntry> audit(@PathVariable String pid,
                                  @RequestHeader(GatewayHeaders.ACCOUNT_ID) String actorId) {
        return audit.list(pid, actorId);
    }
}
