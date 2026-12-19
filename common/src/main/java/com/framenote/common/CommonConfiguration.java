package com.framenote.common;

import com.framenote.common.security.InternalTokenFilter;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

/**
 * Activa la configuración común, comprueba el token interno entre servicios y protege /internal/**.
 * Toda la seguridad y validación JWT se ejecuta únicamente en el API Gateway.
 */
@Configuration
@EnableConfigurationProperties(CommonProperties.class)
public class CommonConfiguration {
    static final String DEV_SECRET_MARKER = "dev-only";
    private static final Logger log = LoggerFactory.getLogger(CommonConfiguration.class);

    public CommonConfiguration(CommonProperties properties, Environment env) {
        String internal = properties.internal() == null ? null : properties.internal().token();
        if (internal == null || internal.length() < 24)
            throw new IllegalStateException("INTERNAL_TOKEN debe tener al menos 24 caracteres");
        if (Arrays.asList(env.getActiveProfiles()).contains("prod") && internal.contains(DEV_SECRET_MARKER))
            throw new IllegalStateException("En producción configura un INTERNAL_TOKEN propio");
        log.info("Servicio {} · servicios conocidos: {}", env.getProperty("spring.application.name"),
                properties.services().keySet());
    }

    @Bean
    FilterRegistrationBean<InternalTokenFilter> internalTokenFilter(CommonProperties properties) {
        FilterRegistrationBean<InternalTokenFilter> registration =
                new FilterRegistrationBean<>(new InternalTokenFilter(properties.internal().token()));
        registration.addUrlPatterns("/internal/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 5);
        return registration;
    }
}
