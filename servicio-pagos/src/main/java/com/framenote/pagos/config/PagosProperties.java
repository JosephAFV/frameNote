package com.framenote.pagos.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuración propia del servicio de pagos. */
@ConfigurationProperties(prefix = "pagos")
public record PagosProperties(String appUrl, String provider, PayPal paypal) {
    /** @param mode "sandbox" o "live" */
    public record PayPal(String clientId, String clientSecret, String mode) {
        public boolean configured() {
            return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
        }

        public String baseUrl() {
            return "live".equalsIgnoreCase(mode) ? "https://api-m.paypal.com" : "https://api-m.sandbox.paypal.com";
        }
    }
}
