package com.framenote.revisiones.infrastructure.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.framenote.revisiones.application.port.GeometryPolicy;
import com.framenote.revisiones.domain.BusinessRules;
import com.framenote.common.domain.RuleViolationException;
import org.springframework.stereotype.Component;

/** Comprueba que el dibujo sea {"paths":[[[x,y],...],...],"colors":["#rrggbb",...]} con valores 0..1. */
@Component
public class JacksonGeometryPolicy implements GeometryPolicy {
    private static final int MAX_PATHS = 200;
    private static final int MAX_POINTS = 5000;

    private final ObjectMapper json;

    public JacksonGeometryPolicy(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public void validate(String geometryJson) {
        if (geometryJson.length() > BusinessRules.MAX_GEOMETRY_LENGTH) throw invalid("El dibujo es demasiado grande");
        JsonNode root;
        try {
            root = json.readTree(geometryJson);
        } catch (Exception error) {
            throw invalid("El dibujo no tiene un formato válido");
        }
        JsonNode paths = root.path("paths");
        if (!paths.isArray() || paths.isEmpty() || paths.size() > MAX_PATHS) throw invalid("El dibujo no tiene trazos válidos");
        int points = 0;
        for (JsonNode path : paths) {
            if (!path.isArray() || path.size() < 2) throw invalid("Cada trazo necesita al menos dos puntos");
            for (JsonNode point : path) {
                if (!point.isArray() || point.size() != 2) throw invalid("Punto de dibujo inválido");
                for (JsonNode value : point)
                    if (!value.isNumber() || value.asDouble() < 0 || value.asDouble() > 1)
                        throw invalid("Las coordenadas del dibujo deben estar entre 0 y 1");
                if (++points > MAX_POINTS) throw invalid("El dibujo tiene demasiados puntos");
            }
        }
        JsonNode colors = root.path("colors");
        if (!colors.isMissingNode()) {
            if (!colors.isArray() || colors.size() > paths.size()) throw invalid("Colores de dibujo inválidos");
            for (JsonNode color : colors)
                if (!color.isTextual() || !color.asText().matches("^#[0-9a-fA-F]{6}$")) throw invalid("Color de trazo inválido");
        }
    }

    private static RuleViolationException invalid(String message) {
        return new RuleViolationException(message);
    }
}
