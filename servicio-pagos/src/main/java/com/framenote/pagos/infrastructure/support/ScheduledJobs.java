package com.framenote.pagos.infrastructure.support;

import com.framenote.pagos.application.BillingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Reintenta activar planes de pagos ya cobrados cuando espacios no respondió a tiempo. */
@Component
public class ScheduledJobs {
    private static final Logger log = LoggerFactory.getLogger(ScheduledJobs.class);
    private final BillingService billing;

    public ScheduledJobs(BillingService billing) {
        this.billing = billing;
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT30S")
    public void retryActivations() {
        int done = billing.retryPendingActivations();
        if (done > 0) log.info("{} plan(es) activado(s) tras reintento", done);
    }
}
