package com.framenote.notificaciones.api;

import com.framenote.common.security.GatewayHeaders;
import com.framenote.notificaciones.application.NotificationService;
import com.framenote.notificaciones.application.Views.NotificationView;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public List<NotificationView> list(@RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return notifications.list(accountId);
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread(@RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return Map.of("count", notifications.unreadCount(accountId));
    }

    @PostMapping("/{id}/read")
    public Map<String, Boolean> read(@PathVariable String id,
                                     @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        notifications.markRead(id, accountId);
        return Map.of("ok", true);
    }

    @PostMapping("/read-all")
    public Map<String, Boolean> readAll(@RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        notifications.markAllRead(accountId);
        return Map.of("ok", true);
    }
}
