package com.framenote.espacios.application;

import java.time.Duration;

/**
 * Valores de configuración que necesitan los casos de uso.
 * @param appUrl dirección pública del frontend, usada en los enlaces de los correos
 */
public record ApplicationSettings(String appUrl, Duration invitationTtl) {
    public ApplicationSettings {
        if (appUrl == null || appUrl.isBlank()) throw new IllegalArgumentException("appUrl requerido");
        appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
    }
}
