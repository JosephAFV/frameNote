package com.framenote.identidad.api;

import com.framenote.identidad.config.IdentidadProperties;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Configuración pública que necesita el frontend (sin secretos). */
@RestController
public class ConfigController {
    private final IdentidadProperties properties;

    public ConfigController(IdentidadProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/api/config")
    public Map<String, Object> config() {
        String clientId = properties.google().enabled() ? properties.google().clientId() : "";
        IdentidadProperties.PublicConfig config = properties.publicConfig();
        return Map.of(
                "googleClientId", clientId,
                "paymentsProvider", config.paymentsProvider() == null ? "simulated" : config.paymentsProvider(),
                "paypalMode", config.paypalMode() == null ? "" : config.paypalMode());
    }
}
