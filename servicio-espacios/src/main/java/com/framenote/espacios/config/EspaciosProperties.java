package com.framenote.espacios.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuración propia del servicio de espacios. */
@ConfigurationProperties(prefix = "espacios")
public record EspaciosProperties(String appUrl, Duration invitationTtl) {}
