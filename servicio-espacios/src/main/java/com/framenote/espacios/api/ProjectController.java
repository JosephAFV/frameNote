package com.framenote.espacios.api;

import com.framenote.espacios.application.*;
import com.framenote.espacios.application.Views.*;
import com.framenote.espacios.domain.Project;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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

    @PatchMapping("/projects/{pid}")
    public Project details(@PathVariable String pid, @RequestBody DetailsRequest r, @AuthenticationPrincipal Jwt jwt) {
        return projects.updateDetails(pid, jwt.getSubject(), new ProjectDetails(r.name(), r.client(), r.description(), r.dueDate()));
    }
    public record InvitationRequest(String token) {}

    @GetMapping("/projects/{pid}/access")
    public ProjectAccess access(@PathVariable String pid, @AuthenticationPrincipal Jwt jwt) {
        return workspaces.projectAccess(pid, jwt.getSubject());
    }

    @PatchMapping("/projects/{pid}/status")
    public Project state(@PathVariable String pid, @RequestBody StateRequest r, @AuthenticationPrincipal Jwt jwt) {
        return projects.changeState(pid, jwt.getSubject(), r.state());
    }

    @GetMapping("/projects/{pid}/members")
    public ProjectMembers members(@PathVariable String pid, @AuthenticationPrincipal Jwt jwt) {
        return projects.members(pid, jwt.getSubject());
    }

    @PostMapping("/projects/{pid}/members")
    public MemberInvitation invite(@PathVariable String pid, @RequestBody MemberRequest r, @AuthenticationPrincipal Jwt jwt) {
        return projects.inviteMember(pid, jwt.getSubject(), r.email(), r.role());
    }

    @DeleteMapping("/projects/{pid}/members/{accountId}")
    public Map<String, Boolean> revoke(@PathVariable String pid, @PathVariable String accountId, @AuthenticationPrincipal Jwt jwt) {
        projects.revokeMember(pid, jwt.getSubject(), accountId);
        return Map.of("revoked", true);
    }

    @DeleteMapping("/projects/{pid}/invitations/{invitationId}")
    public Map<String, Boolean> revokeInvitation(@PathVariable String pid, @PathVariable String invitationId,
                                                 @AuthenticationPrincipal Jwt jwt) {
        projects.revokeInvitation(pid, jwt.getSubject(), invitationId);
        return Map.of("revoked", true);
    }

    @PostMapping("/invitations/accept")
    public ProjectAccess accept(@RequestBody InvitationRequest r, @AuthenticationPrincipal Jwt jwt) {
        return projects.acceptInvitation(r.token(), jwt.getSubject());
    }

    @DeleteMapping("/projects/{pid}")
    public Map<String, Boolean> delete(@PathVariable String pid, @AuthenticationPrincipal Jwt jwt) {
        deletion.deleteProject(pid, jwt.getSubject());
        return Map.of("deleted", true);
    }

    @GetMapping("/projects/{pid}/audit")
    public List<AuditEntry> audit(@PathVariable String pid, @AuthenticationPrincipal Jwt jwt) {
        return audit.list(pid, jwt.getSubject());
    }
}
