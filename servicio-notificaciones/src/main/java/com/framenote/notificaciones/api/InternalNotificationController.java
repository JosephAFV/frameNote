package com.framenote.notificaciones.api;

import com.framenote.notificaciones.application.MailService;
import com.framenote.notificaciones.application.NotificationService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API interna: los demás microservicios crean avisos y piden correos (requiere X-Internal-Token). */
@RestController
@RequestMapping("/internal")
public class InternalNotificationController {
    private final NotificationService notifications;
    private final MailService mail;

    public InternalNotificationController(NotificationService notifications, MailService mail) {
        this.notifications = notifications;
        this.mail = mail;
    }

    public record NotificationRequest(List<String> recipientIds, String message, String link) {}

    public record EmailRequest(String to, String subject, String body) {}

    @PostMapping("/notifications")
    public Map<String, Integer> notify(@RequestBody NotificationRequest request) {
        return Map.of("delivered", notifications.deliver(request.recipientIds(), request.message(), request.link()));
    }

    @PostMapping("/emails")
    public Map<String, Boolean> email(@RequestBody EmailRequest request) {
        mail.send(request.to(), request.subject(), request.body());
        return Map.of("queued", true);
    }
}
