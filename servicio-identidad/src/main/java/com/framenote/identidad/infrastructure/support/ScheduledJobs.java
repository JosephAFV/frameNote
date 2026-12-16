package com.framenote.identidad.infrastructure.support;

import com.framenote.identidad.application.AuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tareas periódicas del servicio de identidad. */
@Component
public class ScheduledJobs {
    private static final Logger log = LoggerFactory.getLogger(ScheduledJobs.class);
    private final AuthService auth;

    public ScheduledJobs(AuthService auth) {
        this.auth = auth;
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void purgeSessions() {
        int removed = auth.purgeExpiredSessions();
        if (removed > 0) log.info("{} sesión(es) vencida(s) eliminadas", removed);
    }
}
