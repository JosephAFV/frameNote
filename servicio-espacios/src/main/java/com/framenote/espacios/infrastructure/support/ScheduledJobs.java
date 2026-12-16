package com.framenote.espacios.infrastructure.support;

import com.framenote.espacios.application.PlanService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tareas periódicas del servicio de espacios. */
@Component
public class ScheduledJobs {
    private static final Logger log = LoggerFactory.getLogger(ScheduledJobs.class);
    private final PlanService plans;

    public ScheduledJobs(PlanService plans) {
        this.plans = plans;
    }

    @Scheduled(fixedDelayString = "PT15M", initialDelayString = "PT1M")
    public void expirePlans() {
        int expired = plans.expirePlans();
        if (expired > 0) log.info("{} espacio(s) volvieron al plan Free por vencimiento", expired);
    }
}
