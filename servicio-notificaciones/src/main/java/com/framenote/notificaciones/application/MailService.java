package com.framenote.notificaciones.application;

import com.framenote.common.domain.RuleViolationException;
import com.framenote.common.domain.Texts;
import com.framenote.notificaciones.application.port.EmailSender;

/** Envía los correos que piden los demás servicios (restablecer contraseña, invitaciones, recibos). */
public class MailService {
    private final EmailSender sender;

    public MailService(EmailSender sender) {
        this.sender = sender;
    }

    public void send(String to, String subject, String body) {
        String address = Texts.normalizeEmail(to);
        if (subject == null || subject.isBlank() || body == null || body.isBlank())
            throw new RuleViolationException("Asunto y contenido son obligatorios");
        sender.send(address, subject.strip(), body);
    }
}
