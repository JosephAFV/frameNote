package com.framenote.revisiones;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Servicio de revisiones: observaciones sobre un instante del video, dibujos y conversación. */
@SpringBootApplication(scanBasePackages = {"com.framenote.revisiones", "com.framenote.common"})
@EnableScheduling
public class RevisionesApplication {
    public static void main(String[] args) {
        SpringApplication.run(RevisionesApplication.class, args);
    }
}
