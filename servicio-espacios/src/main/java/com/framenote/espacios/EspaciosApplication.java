package com.framenote.espacios;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Servicio de espacios: espacios de trabajo, proyectos, integrantes, invitaciones, estados, cuota y auditoría. */
@SpringBootApplication(scanBasePackages = {"com.framenote.espacios", "com.framenote.common"})
@EnableScheduling
public class EspaciosApplication {
    public static void main(String[] args) {
        SpringApplication.run(EspaciosApplication.class, args);
    }
}
