package com.framenote.notificaciones.api;

import com.framenote.notificaciones.application.NotificationService;
import com.framenote.notificaciones.application.Views.NotificationView;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public List<NotificationView> list(@AuthenticationPrincipal Jwt jwt) {
        return notifications.list(jwt.getSubject());
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("count", notifications.unreadCount(jwt.getSubject()));
    }

    @PostMapping("/{id}/read")
    public Map<String, Boolean> read(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        notifications.markRead(id, jwt.getSubject());
        return Map.of("ok", true);
    }

    @PostMapping("/read-all")
    public Map<String, Boolean> readAll(@AuthenticationPrincipal Jwt jwt) {
        notifications.markAllRead(jwt.getSubject());
        return Map.of("ok", true);
    }
}
