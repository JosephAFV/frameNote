package com.framenote.notificaciones.config;

import com.framenote.notificaciones.application.MailService;
import com.framenote.notificaciones.application.NotificationService;
import com.framenote.notificaciones.application.port.EmailSender;
import com.framenote.notificaciones.application.port.NotificationStore;
import com.framenote.notificaciones.infrastructure.mail.EmailSenders;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;

/** Raíz de composición del servicio de notificaciones. */
@Configuration
public class ApplicationConfig {
    private static final Logger log = LoggerFactory.getLogger(ApplicationConfig.class);

    /** Hilo propio para el SMTP: el servicio que pidió el correo no espera al servidor de correo. */
    @Bean(destroyMethod = "shutdown")
    ExecutorService mailExecutor() {
        return Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "correo");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Bean
    EmailSender emailSender(ObjectProvider<JavaMailSender> mailer, Environment env, ExecutorService mailExecutor,
                            @Value("${notificaciones.mail.from}") String from) {
        String host = env.getProperty("spring.mail.host");
        JavaMailSender sender = mailer.getIfAvailable();
        EmailSender delegate;
        if (host != null && !host.isBlank() && sender != null) {
            log.info("Correo: SMTP {}", host);
            delegate = EmailSenders.smtp(sender, from);
        } else {
            log.warn("Correo: SMTP_HOST no configurado; los correos se mostrarán en el log");
            delegate = EmailSenders.logging();
        }
        return (to, subject, body) -> mailExecutor.submit(() -> delegate.send(to, subject, body));
    }

    @Bean
    NotificationService notificationService(NotificationStore notifications) {
        return new NotificationService(notifications);
    }

    @Bean
    MailService mailService(EmailSender sender) {
        return new MailService(sender);
    }
}
