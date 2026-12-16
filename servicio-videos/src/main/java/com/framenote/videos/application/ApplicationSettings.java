package com.framenote.videos.application;

import java.time.Duration;

/** Valores de configuración que necesitan los casos de uso de videos. */
public record ApplicationSettings(Duration mediaLinkTtl) {}
