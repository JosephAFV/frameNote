package com.framenote.application;

import java.time.Duration;

/**
 * Valores de configuración que necesitan los casos de uso.
 * @param appUrl dirección pública del frontend, usada en correos y retornos de pago
 */
public record ApplicationSettings(String appUrl, Duration refreshTokenTtl, Duration passwordResetTtl,
                                  Duration invitationTtl, Duration mediaLinkTtl) {
    public ApplicationSettings {
        if (appUrl == null || appUrl.isBlank()) throw new IllegalArgumentException("appUrl requerido");
        appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
    }
}
