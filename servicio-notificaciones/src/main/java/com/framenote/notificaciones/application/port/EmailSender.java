package com.framenote.notificaciones.application.port;

public interface EmailSender {
    void send(String to, String subject, String body);
}
