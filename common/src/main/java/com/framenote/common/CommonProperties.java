package com.framenote.common;

import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración que comparten todos los microservicios.
 *
 * @param publicPaths rutas sin token, con el formato "MÉTODO /ruta/**" (por ejemplo "GET /api/config")
 * @param services    dirección interna de cada microservicio, por nombre (identidad, espacios, ...)
 */
@ConfigurationProperties(prefix = "framenote")
public record CommonProperties(Jwt jwt, Internal internal, List<String> publicPaths, Map<String, String> services) {

    public record Jwt(String secret, String issuer) {}

    /** @param token secreto compartido para las llamadas entre servicios (encabezado X-Internal-Token) */
    public record Internal(String token) {}

    public CommonProperties {
        publicPaths = publicPaths == null ? List.of() : publicPaths;
        services = services == null ? Map.of() : services;
    }
}
