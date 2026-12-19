package com.framenote.espacios.application;

import com.framenote.common.domain.NotFoundException;
import com.framenote.common.domain.Plan;
import com.framenote.common.domain.RuleViolationException;
import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.AccountDirectory.AccountSummary;
import com.framenote.common.internal.Notifier;
import com.framenote.espacios.application.Views.PlanState;
import com.framenote.espacios.application.port.PlanExtensionStore;
import com.framenote.espacios.application.port.WorkspaceStore;
import com.framenote.espacios.domain.PlanExtension;
import com.framenote.espacios.domain.Workspace;
import java.time.Clock;
import java.time.Instant;

/**
 * Plan vigente de cada espacio. El servicio de pagos confirma el cobro y pide aquí extender el periodo;
 * una tarea periódica devuelve al plan Free los espacios cuyo periodo pagado terminó.
 */
public class PlanService {
    private final WorkspaceStore workspaces;
    private final PlanExtensionStore extensions;
    private final Notifier notifier;
    private final AccountDirectory directory;
    private final ApplicationSettings settings;
    private final Clock clock;

    public PlanService(WorkspaceStore workspaces, PlanExtensionStore extensions, Notifier notifier, AccountDirectory directory,
                       ApplicationSettings settings, Clock clock) {
        this.workspaces = workspaces;
        this.extensions = extensions;
        this.notifier = notifier;
        this.directory = directory;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Suma un periodo del plan comprado. Lo llama el servicio de pagos después de capturar el cobro.
     * Es idempotente por pago: repetir la llamada con el mismo paymentId no extiende otra vez.
     */
    public PlanState extend(String workspaceId, String planId, String paymentId) {
        if (paymentId == null || paymentId.isBlank()) throw new RuleViolationException("Pago requerido");
        Plan plan = Plan.of(planId);
        if (!plan.isPaid()) throw new RuleViolationException("El plan Free no requiere pago");
        Workspace workspace = workspaces.lockById(workspaceId).orElseThrow(NotFoundException::new);
        if (extensions.findById(paymentId).isEmpty()) {
            workspace.extendPlan(plan, clock.instant());
            workspaces.save(workspace);
            PlanExtension extension = new PlanExtension();
            extension.id = paymentId;
            extension.workspaceId = workspaceId;
            extension.plan = plan.name();
            extensions.save(extension);
        }
        return new PlanState(workspace.id, workspace.plan, workspace.planExpiresAt);
    }

    /** Devuelve al plan Free los espacios cuyo periodo pagado terminó. Los archivos se conservan. */
    public int expirePlans() {
        Instant now = clock.instant();
        int count = 0;
        for (Workspace candidate : workspaces.findByPlanNotAndPlanExpiresAtBefore(Plan.FREE.name(), now)) {
            Workspace workspace = workspaces.lockById(candidate.id).orElse(null);
            if (workspace == null || !workspace.planExpired(now)) continue;
            String previous = workspace.currentPlan().displayName();
            workspace.applyPlan(Plan.FREE, null);
            workspaces.save(workspace);
            notifier.notify(workspace.ownerId, "Tu plan " + previous
                    + " venció. El espacio volvió al plan Free; tus videos se conservan.", "/billing");
            AccountSummary owner = directory.byIds(java.util.List.of(workspace.ownerId)).get(workspace.ownerId);
            if (owner != null) notifier.email(owner.email(), "Tu plan de FrameNote venció",
                    "Hola " + owner.name() + ",\n\nEl periodo del plan " + previous + " terminó y tu espacio volvió "
                            + "al plan Free. Tus videos se conservan, pero no podrás subir más mientras superes la cuota.\n\n"
                            + "Renueva aquí: " + settings.appUrl() + "/#/billing\n\n— FrameNote");
            count++;
        }
        return count;
    }
}
