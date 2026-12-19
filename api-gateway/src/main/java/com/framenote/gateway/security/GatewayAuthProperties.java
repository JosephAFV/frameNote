package com.framenote.gateway.security;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración de seguridad JWT centralizada exclusivamente en el API Gateway.
 *
 * @param jwt                 secreto HS256, emisor y tiempo de vida del access token
 * @param publicPaths         rutas públicas bajo /api/** que no requieren JWT
 * @param sessionIssuingPaths rutas cuya respuesta exitosa recibe un JWT firmado por el Gateway
 */
@ConfigurationProperties(prefix = "gateway.auth")
public record GatewayAuthProperties(Jwt jwt, List<String> publicPaths, List<String> sessionIssuingPaths) {

    public record Jwt(String secret, String issuer, Duration accessTtl) {
        public Jwt {
            accessTtl = accessTtl == null ? Duration.ofMinutes(15) : accessTtl;
        }
    }

    public GatewayAuthProperties {
        publicPaths = publicPaths == null ? List.of() : List.copyOf(publicPaths);
        sessionIssuingPaths = sessionIssuingPaths == null ? List.of() : List.copyOf(sessionIssuingPaths);
    }
}
