package com.framenote.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuración propia de FrameNote, leída de application.yml y de variables de entorno. */
@ConfigurationProperties(prefix = "framenote")
public record FrameNoteProperties(
        String appUrl,
        List<String> corsOrigins,
        Jwt jwt,
        Session session,
        Duration passwordResetTtl,
        Duration invitationTtl,
        Media media,
        Google google,
        Mail mail,
        Payments payments,
        RateLimit rateLimit) {

    public record Jwt(String secret, String issuer, Duration accessTtl) {}

    public record Session(Duration refreshTtl, boolean cookieSecure) {}

    public record Media(String dir, Duration linkTtl) {}

    public record Google(String clientId) {
        public boolean enabled() { return clientId != null && !clientId.isBlank(); }
    }

    public record Mail(String from) {}

    /** @param provider "paypal" o "simulated" (solo desarrollo) */
    public record Payments(String provider, PayPal paypal) {}

    /** @param mode "sandbox" o "live" */
    public record PayPal(String clientId, String clientSecret, String mode) {
        public boolean configured() {
            return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
        }

        public String baseUrl() {
            return "live".equalsIgnoreCase(mode) ? "https://api-m.paypal.com" : "https://api-m.sandbox.paypal.com";
        }
    }

    /** Intentos permitidos por minuto y por IP en los endpoints de autenticación. */
    public record RateLimit(int authPerMinute) {}
}
