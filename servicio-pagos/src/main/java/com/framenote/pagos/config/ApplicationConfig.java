package com.framenote.pagos.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.Notifier;
import com.framenote.pagos.application.ApplicationSettings;
import com.framenote.pagos.application.BillingService;
import com.framenote.pagos.application.port.*;
import com.framenote.pagos.infrastructure.payments.PayPalPaymentGateway;
import com.framenote.pagos.infrastructure.payments.SimulatedPaymentGateway;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Raíz de composición del servicio de pagos. */
@Configuration
@EnableConfigurationProperties(PagosProperties.class)
public class ApplicationConfig {
    private static final Logger log = LoggerFactory.getLogger(ApplicationConfig.class);

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    PaymentGateway paymentGateway(PagosProperties p, ObjectMapper json) {
        if ("paypal".equalsIgnoreCase(p.provider())) {
            if (!p.paypal().configured())
                throw new IllegalStateException("PAYMENTS_PROVIDER=paypal requiere PAYPAL_CLIENT_ID y PAYPAL_CLIENT_SECRET");
            log.info("Pagos: PayPal ({})", p.paypal().mode());
            return new PayPalPaymentGateway(p.paypal(), json);
        }
        log.warn("Pagos: pasarela SIMULADA (sin cobros reales). Usa PAYMENTS_PROVIDER=paypal para cobrar.");
        return new SimulatedPaymentGateway();
    }

    @Bean
    BillingService billingService(WorkspacePlans workspaces, PaymentStore payments, AccountDirectory directory,
                                  PaymentGateway gateway, Notifier notifier, PagosProperties p, Clock clock) {
        return new BillingService(workspaces, payments, directory, gateway, notifier,
                new ApplicationSettings(p.appUrl()), clock);
    }
}
