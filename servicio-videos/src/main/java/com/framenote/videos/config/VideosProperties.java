package com.framenote.videos.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuración propia del servicio de videos. */
@ConfigurationProperties(prefix = "videos")
public record VideosProperties(Media media) {
    public record Media(String dir, Duration linkTtl) {}
}
