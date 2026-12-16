package com.framenote.videos.infrastructure.support;

import com.framenote.videos.application.MediaCleanupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Limpieza periódica de archivos de versiones borradas. */
@Component
public class ScheduledJobs {
    private static final Logger log = LoggerFactory.getLogger(ScheduledJobs.class);
    private final MediaCleanupService cleanup;

    public ScheduledJobs(MediaCleanupService cleanup) {
        this.cleanup = cleanup;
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
}
