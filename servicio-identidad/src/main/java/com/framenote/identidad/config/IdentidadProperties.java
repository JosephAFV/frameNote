package com.framenote.identidad.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuración propia del servicio de identidad. */
@ConfigurationProperties(prefix = "identidad")
public record IdentidadProperties(
        String appUrl,
        Duration accessTtl,
        Session session,
        Duration passwordResetTtl,
        Google google,
        PublicConfig publicConfig,
        RateLimit rateLimit) {

    public record Session(Duration refreshTtl, boolean cookieSecure) {}

    public record Google(String clientId) {
        public boolean enabled() { return clientId != null && !clientId.isBlank(); }
    }

    /** Datos públicos que el frontend lee en /api/config (proveedor de pagos y modo de PayPal). */
    public record PublicConfig(String paymentsProvider, String paypalMode) {}

    /** Intentos permitidos por minuto y por IP en los endpoints de autenticación. */
    public record RateLimit(int authPerMinute) {}
}
