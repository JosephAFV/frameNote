package com.framenote.videos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Servicio de videos: videos, versiones MP4, almacenamiento y reproducción con enlaces firmados. */
@SpringBootApplication(scanBasePackages = {"com.framenote.videos", "com.framenote.common"})
@EnableScheduling
public class VideosApplication {
    public static void main(String[] args) {
        SpringApplication.run(VideosApplication.class, args);
    }
}
