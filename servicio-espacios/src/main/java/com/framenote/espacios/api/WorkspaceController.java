package com.framenote.espacios.api;

import com.framenote.common.security.GatewayHeaders;
import com.framenote.espacios.application.ProjectService;
import com.framenote.espacios.application.Views.WorkspaceAccess;
import com.framenote.espacios.application.Views.WorkspaceUsage;
import com.framenote.espacios.application.WorkspaceService;
import com.framenote.espacios.domain.Project;
import java.util.List;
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

    public record ProjectRequest(String name, String client, String description, java.time.LocalDate dueDate) {}

    @GetMapping("/workspace-access")
    public List<WorkspaceAccess> access(@RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return workspaces.accessibleWorkspaces(accountId);
    }

    @GetMapping("/workspaces/{wid}/usage")
    public WorkspaceUsage usage(@PathVariable String wid,
                                @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return workspaces.usage(wid, accountId);
    }

    @PostMapping("/workspaces/{wid}/projects")
    public Project create(@PathVariable String wid, @RequestBody ProjectRequest r,
                          @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return projects.create(wid, accountId,
                new com.framenote.espacios.application.Views.ProjectDetails(r.name(), r.client(), r.description(), r.dueDate()));
    }

    /** Panel principal: todos los proyectos en los que participa la cuenta. */
    @GetMapping("/projects")
    public List<com.framenote.espacios.application.Views.ProjectCard> dashboard(
            @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return projects.dashboard(accountId);
    }

    @GetMapping("/workspaces/{wid}/projects")
    public List<Project> list(@PathVariable String wid,
                              @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return projects.list(wid, accountId);
    }
}
