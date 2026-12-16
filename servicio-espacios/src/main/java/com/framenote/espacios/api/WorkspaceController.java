package com.framenote.espacios.api;

import com.framenote.espacios.application.ProjectService;
import com.framenote.espacios.application.Views.WorkspaceAccess;
import com.framenote.espacios.application.Views.WorkspaceUsage;
import com.framenote.espacios.application.WorkspaceService;
import com.framenote.espacios.domain.Project;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class WorkspaceController {
    private final WorkspaceService workspaces;
    private final ProjectService projects;

    public WorkspaceController(WorkspaceService workspaces, ProjectService projects) {
        this.workspaces = workspaces;
        this.projects = projects;
    }

    public record ProjectRequest(String name) {}

    @GetMapping("/workspace-access")
    public List<WorkspaceAccess> access(@AuthenticationPrincipal Jwt jwt) {
        return workspaces.accessibleWorkspaces(jwt.getSubject());
    }

    @GetMapping("/workspaces/{wid}/usage")
    public WorkspaceUsage usage(@PathVariable String wid, @AuthenticationPrincipal Jwt jwt) {
        return workspaces.usage(wid, jwt.getSubject());
    }

    @PostMapping("/workspaces/{wid}/projects")
    public Project create(@PathVariable String wid, @RequestBody ProjectRequest r, @AuthenticationPrincipal Jwt jwt) {
        return projects.create(wid, jwt.getSubject(), r.name());
    }

    @GetMapping("/workspaces/{wid}/projects")
    public List<Project> list(@PathVariable String wid, @AuthenticationPrincipal Jwt jwt) {
        return projects.list(wid, jwt.getSubject());
    }
}
