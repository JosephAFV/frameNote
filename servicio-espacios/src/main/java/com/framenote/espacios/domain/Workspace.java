package com.framenote.espacios.domain;

import com.framenote.common.domain.*;
import java.time.Instant;

public class Workspace {
    public String id = java.util.UUID.randomUUID().toString();
    public String ownerId;
    public String name;
    public String plan;
    public long maxBytes;
    public long usedBytes;
    public long reservedBytes;
    public int maxProjects;
    /** Fin del periodo pagado. Nulo en el plan Free. */
    public Instant planExpiresAt;
    public Instant createdAt = Instant.now();

    public Workspace() {}

    public Plan currentPlan() { return Plan.of(plan); }

    /** Aplica los límites del plan indicado. */
    public void applyPlan(Plan next, Instant expiresAt) {
        plan = next.name();
        maxBytes = next.maxStorageBytes();
        maxProjects = next.maxActiveProjects();
        planExpiresAt = next.isPaid() ? expiresAt : null;
    }

    /** Un pago extiende el periodo vigente si es el mismo plan; si cambia de plan empieza ahora. */
    public void extendPlan(Plan purchased, Instant now) {
        Instant base = purchased.name().equals(plan) && planExpiresAt != null && planExpiresAt.isAfter(now)
                ? planExpiresAt : now;
        applyPlan(purchased, base.plus(java.time.Duration.ofDays(Plan.BILLING_PERIOD_DAYS))
                .truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    public boolean planExpired(Instant now) {
        return currentPlan().isPaid() && planExpiresAt != null && !planExpiresAt.isAfter(now);
    }
}
