package com.framenote.api;

import com.framenote.application.BillingService;
import com.framenote.config.FrameNoteProperties;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Configuración pública que necesita el frontend (sin secretos). */
@RestController
public class ConfigController {
    private final FrameNoteProperties properties;
    private final BillingService billing;

    public ConfigController(FrameNoteProperties properties, BillingService billing) {
        this.properties = properties;
        this.billing = billing;
    }

    @GetMapping("/api/config")
    public Map<String, Object> config() {
        String clientId = properties.google().enabled() ? properties.google().clientId() : "";
        return Map.of(
                "googleClientId", clientId,
                "paymentsProvider", billing.provider(),
                "paypalMode", properties.payments().paypal().mode() == null ? "" : properties.payments().paypal().mode());
    }
}
