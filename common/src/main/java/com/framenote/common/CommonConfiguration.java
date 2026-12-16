package com.framenote.common;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Activa la configuración común y comprueba los secretos al arrancar. */
@Configuration
@EnableConfigurationProperties(CommonProperties.class)
public class CommonConfiguration {
    static final String DEV_SECRET_MARKER = "dev-only";
    private static final Logger log = LoggerFactory.getLogger(CommonConfiguration.class);

    public CommonConfiguration(CommonProperties properties, Environment env) {
        String secret = properties.jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalStateException("JWT_SECRET debe tener al menos 32 caracteres");
        String internal = properties.internal() == null ? null : properties.internal().token();
        if (internal == null || internal.length() < 24)
            throw new IllegalStateException("INTERNAL_TOKEN debe tener al menos 24 caracteres");
        if (Arrays.asList(env.getActiveProfiles()).contains("prod")
                && (secret.contains(DEV_SECRET_MARKER) || internal.contains(DEV_SECRET_MARKER)))
            throw new IllegalStateException("En producción configura JWT_SECRET e INTERNAL_TOKEN propios");
        log.info("Servicio {} · servicios conocidos: {}", env.getProperty("spring.application.name"),
                properties.services().keySet());
    }
}
