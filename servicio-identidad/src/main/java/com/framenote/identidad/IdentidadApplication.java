package com.framenote.identidad;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Servicio de identidad: cuentas, inicio de sesión (contraseña y Google), JWT y sesiones. */
@SpringBootApplication(scanBasePackages = {"com.framenote.identidad", "com.framenote.common"})
@EnableScheduling
public class IdentidadApplication {
    public static void main(String[] args) {
        SpringApplication.run(IdentidadApplication.class, args);
    }
}
