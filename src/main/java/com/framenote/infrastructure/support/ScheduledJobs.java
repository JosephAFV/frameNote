package com.framenote.infrastructure.support;

import com.framenote.application.AuthService;
import com.framenote.application.BillingService;
import com.framenote.application.MediaCleanupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tareas periódicas. Cada llamada a un servicio de aplicación abre su propia transacción. */
@Component
public class ScheduledJobs {
    private static final Logger log = LoggerFactory.getLogger(ScheduledJobs.class);

    private final MediaCleanupService cleanup;
    private final BillingService billing;
    private final AuthService auth;

    public ScheduledJobs(MediaCleanupService cleanup, BillingService billing, AuthService auth) {
        this.cleanup = cleanup;
        this.billing = billing;
        this.auth = auth;
    }

    @Scheduled(fixedDelayString = "PT10S", initialDelayString = "PT15S")
    public void purgeDeletedMedia() {
        for (String versionId : cleanup.pendingPurges()) {
            try {
                cleanup.purge(versionId);
            } catch (Exception error) {
                log.warn("Se reintentará limpiar la versión {}: {}", versionId, error.getMessage());
            }
        }
    }

    @Scheduled(fixedDelayString = "PT15M", initialDelayString = "PT1M")
    public void expirePlans() {
        int expired = billing.expirePlans();
        if (expired > 0) log.info("{} espacio(s) volvieron al plan Free por vencimiento", expired);
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void purgeSessions() {
        int removed = auth.purgeExpiredSessions();
        if (removed > 0) log.info("{} sesión(es) vencida(s) eliminadas", removed);
    }
}
