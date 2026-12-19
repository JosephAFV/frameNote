package com.framenote.common;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración que comparten los microservicios internos.
 * La seguridad y emisión/validación de JWT pertenecen exclusivamente al API Gateway.
 *
 * @param internal secreto compartido para llamadas internas (/internal/**)
 * @param services dirección interna de cada microservicio, por nombre (identidad, espacios, ...)
 */
@ConfigurationProperties(prefix = "framenote")
public record CommonProperties(Internal internal, Map<String, String> services) {

    /** @param token secreto compartido para las llamadas entre servicios (encabezado X-Internal-Token) */
    public record Internal(String token) {}

    public CommonProperties {
        services = services == null ? Map.of() : services;
    }
}
