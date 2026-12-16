package com.framenote.pagos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Servicio de pagos: planes, cobros con PayPal y confirmación de pagos. */
@SpringBootApplication(scanBasePackages = {"com.framenote.pagos", "com.framenote.common"})
@EnableScheduling
public class PagosApplication {
    public static void main(String[] args) {
        SpringApplication.run(PagosApplication.class, args);
    }
}
