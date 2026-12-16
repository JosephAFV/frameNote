package com.framenote.notificaciones.infrastructure.mail;

import com.framenote.notificaciones.application.port.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** Adaptadores de correo. El de SMTP se activa al configurar SMTP_HOST; si no, se registra en el log. */
public final class EmailSenders {
    private static final Logger log = LoggerFactory.getLogger(EmailSenders.class);

    private EmailSenders() {}

    public static EmailSender smtp(JavaMailSender mailer, String from) {
        return (to, subject, body) -> {
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(from);
                message.setTo(to);
                message.setSubject(subject);
                message.setText(body);
                mailer.send(message);
            } catch (RuntimeException error) {
                // El correo se envía después de confirmar la transacción: un fallo no deshace la operación.
                log.error("No se pudo enviar el correo «{}» a {}", subject, to, error);
            }
        };
    }

    /** Modo desarrollo: muestra el correo en el log para copiar enlaces de prueba. */
    public static EmailSender logging() {
        return (to, subject, body) -> log.info("""

                ===== CORREO (modo desarrollo, configura SMTP_HOST para enviarlo) =====
                Para: {}
                Asunto: {}

                {}
                ======================================================================""", to, subject, body);
    }
}
