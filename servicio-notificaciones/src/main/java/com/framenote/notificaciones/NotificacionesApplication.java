package com.framenote.notificaciones;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Servicio de notificaciones: avisos dentro de la aplicación y envío de correos. */
@SpringBootApplication(scanBasePackages = {"com.framenote.notificaciones", "com.framenote.common"})
@EnableScheduling
public class NotificacionesApplication {
    public static void main(String[] args) {
        SpringApplication.run(NotificacionesApplication.class, args);
    }
}
