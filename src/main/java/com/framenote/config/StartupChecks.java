package com.framenote.config;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Evita arrancar en producción con secretos de desarrollo o con la pasarela simulada. */
@Component
public class StartupChecks {
    static final String DEV_SECRET_MARKER = "dev-only";
    private static final Logger log = LoggerFactory.getLogger(StartupChecks.class);

    public StartupChecks(FrameNoteProperties properties, Environment env) {
        String secret = properties.jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalStateException("JWT_SECRET debe tener al menos 32 caracteres");
        boolean production = Arrays.asList(env.getActiveProfiles()).contains("prod");
        if (!production) return;
        if (secret.contains(DEV_SECRET_MARKER))
            throw new IllegalStateException("Configura un JWT_SECRET propio para producción");
        if (!"paypal".equalsIgnoreCase(properties.payments().provider()))
            throw new IllegalStateException("En producción configura PAYMENTS_PROVIDER=paypal");
        if (!properties.session().cookieSecure())
            throw new IllegalStateException("En producción COOKIE_SECURE debe ser true (requiere HTTPS)");
        if (!properties.appUrl().startsWith("https://"))
            log.warn("APP_URL no usa HTTPS: {}", properties.appUrl());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ready() {
        log.info("FrameNote listo");
    }
}
