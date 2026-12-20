package com.framenote.espacios.api;

import com.framenote.espacios.application.*;
import com.framenote.espacios.application.Views.*;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/**
 * API interna: la usan identidad, videos, revisiones y pagos (requiere X-Internal-Token).
 * El gateway nunca enruta /internal/**.
 */
@RestController
@RequestMapping("/internal")
public class InternalController {
    private final WorkspaceService workspaces;
    private final ProjectService projects;
    private final StorageService storage;
    private final PlanService plans;
    private final AuditService audit;

    public InternalController(WorkspaceService workspaces, ProjectService projects, StorageService storage,
                              PlanService plans, AuditService audit) {
        this.workspaces = workspaces;
        this.projects = projects;
        this.storage = storage;
        this.plans = plans;
        this.audit = audit;
    }

    public record NewWorkspace(String ownerId, String ownerName) {}

    public record Acceptance(String token, String accountId) {}

    public record StorageChange(String accountId, long bytes) {}

    public record PlanChange(String plan, String paymentId) {}

    public record AuditEvent(String actorId, String action) {}

    @PostMapping("/workspaces")
    public WorkspaceAccess createWorkspace(@RequestBody NewWorkspace r) {
        return workspaces.createPersonalWorkspace(r.ownerId(), r.ownerName());
    }

    @PostMapping("/invitations/accept")
    public Map<String, String> accept(@RequestBody Acceptance r) {
        return Map.of("projectId", projects.acceptInvitation(r.token(), r.accountId()).project().id);
    }

    @GetMapping("/projects/{pid}/context")
    public ProjectContext context(@PathVariable String pid, @RequestParam String accountId) {
        return workspaces.projectContext(pid, accountId);
    }

    @PostMapping("/projects/{pid}/storage/reserve")
    public Map<String, Boolean> reserve(@PathVariable String pid, @RequestBody StorageChange r) {
        storage.reserve(pid, r.accountId(), r.bytes());
        return Map.of("reserved", true);
    }

    @PostMapping("/projects/{pid}/storage/release")
    public Map<String, Boolean> release(@PathVariable String pid, @RequestBody StorageChange r) {
        storage.release(pid, r.bytes());
        return Map.of("released", true);
    }

    @PostMapping("/projects/{pid}/audit")
    public Map<String, Boolean> record(@PathVariable String pid, @RequestBody AuditEvent r) {
        audit.record(pid, r.actorId(), r.action());
        return Map.of("recorded", true);
    }

    @GetMapping("/workspaces/{wid}/owner")
    public OwnerWorkspace owner(@PathVariable String wid, @RequestParam String accountId) {
        return workspaces.ownerWorkspace(wid, accountId);
    }

    @PostMapping("/workspaces/{wid}/plan")
    public PlanState extendPlan(@PathVariable String wid, @RequestBody PlanChange r) {
        return plans.extend(wid, r.plan(), r.paymentId());
    }

    /** Consulta interna usada por servicio-anuncios para ocultar publicidad en planes PRO y STUDIO. */
    @GetMapping("/accounts/{accountId}/plan")
    public Map<String, Object> accountPlan(
            @PathVariable String accountId,
            @RequestParam(required = false) String workspaceId,
            @RequestParam(required = false) String projectId) {
        var plan = workspaces.effectivePlan(accountId, workspaceId, projectId);
        return Map.of("plan", plan.name(), "adsFree", plan != com.framenote.common.domain.Plan.FREE);
    }

    /** Consulta interna usada por servicio-asistente para priorizar y recomendar proyectos/videos a revisar. */
    @GetMapping("/accounts/{accountId}/dashboard")
    public java.util.List<ProjectCard> accountDashboard(@PathVariable String accountId) {
        return projects.dashboard(accountId);
    }
}
