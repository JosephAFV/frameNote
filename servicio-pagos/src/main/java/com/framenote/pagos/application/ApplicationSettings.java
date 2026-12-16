package com.framenote.pagos.application;

/** @param appUrl dirección pública del frontend, usada para volver desde la pasarela y en los recibos */
public record ApplicationSettings(String appUrl) {
    public ApplicationSettings {
        if (appUrl == null || appUrl.isBlank()) throw new IllegalArgumentException("appUrl requerido");
        appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
    }
}
