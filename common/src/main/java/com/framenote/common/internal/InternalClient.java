package com.framenote.common.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.framenote.common.CommonProperties;
import com.framenote.common.domain.*;
import com.framenote.common.security.InternalTokenFilter;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Cliente HTTP para hablar con otro microservicio por la red interna.
 * <ul>
 *   <li>Agrega el secreto compartido en X-Internal-Token.</li>
 *   <li>Convierte las respuestas {"error","code"} en la misma excepción de dominio que las produjo, así un 403
 *   del servicio de espacios llega como 403 al navegador aunque la petición entrara por otro servicio.</li>
 *   <li>Si el otro servicio no responde lanza {@link ServiceUnavailableException} (HTTP 503).</li>
 * </ul>
 */
@Component
public class InternalClient {
    private static final Logger log = LoggerFactory.getLogger(InternalClient.class);
    private final CommonProperties properties;
    private final ObjectMapper json;
    private final Map<String, RestClient> clients = new ConcurrentHashMap<>();

    public InternalClient(CommonProperties properties, ObjectMapper json) {
        this.properties = properties;
        this.json = json;
    }

    public <T> T get(String service, String path, Class<T> type, Object... uriVariables) {
        return call(service, () -> client(service).get().uri(path, uriVariables).retrieve()
                .onStatus(HttpStatusCode::isError, (req, res) -> fail(service, res.getStatusCode(), res.getBody().readAllBytes()))
                .body(type));
    }

    public <T> T get(String service, String path, ParameterizedTypeReference<T> type, Object... uriVariables) {
        return call(service, () -> client(service).get().uri(path, uriVariables).retrieve()
                .onStatus(HttpStatusCode::isError, (req, res) -> fail(service, res.getStatusCode(), res.getBody().readAllBytes()))
                .body(type));
    }

    public <T> T post(String service, String path, Object body, Class<T> type, Object... uriVariables) {
        return call(service, () -> client(service).post().uri(path, uriVariables)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body == null ? Map.of() : body)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (req, res) -> fail(service, res.getStatusCode(), res.getBody().readAllBytes()))
                .body(type));
    }

    /** POST sin respuesta útil. */
    public void send(String service, String path, Object body, Object... uriVariables) {
        post(service, path, body, Void.class, uriVariables);
    }

    private <T> T call(String service, java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (ResourceAccessException error) {
            log.warn("El servicio {} no respondió: {}", service, error.getMessage());
            throw new ServiceUnavailableException("El servicio de " + service + " no está disponible. Intenta de nuevo.");
        }
    }

    private void fail(String service, HttpStatusCode status, byte[] body) {
        String message = null;
        try {
            JsonNode node = json.readTree(body);
            if (node != null && node.hasNonNull("error")) message = node.get("error").asText();
        } catch (Exception ignored) {
            // Respuesta sin el formato habitual.
        }
        int code = status.value();
        if (message == null) message = code == 404 ? "Recurso no encontrado" : "Error en el servicio de " + service;
        switch (code) {
            case 400 -> throw new RuleViolationException(message);
            case 401 -> throw new AuthenticationFailedException(message);
            case 403 -> throw new ForbiddenException(message);
            case 404 -> throw new NotFoundException(message);
            default -> {
                log.warn("Error {} del servicio {}: {}", code, service, message);
                throw new ServiceUnavailableException("El servicio de " + service + " falló. Intenta de nuevo.");
            }
        }
    }

    private RestClient client(String service) {
        return clients.computeIfAbsent(service, name -> {
            String base = properties.services().get(name);
            if (base == null || base.isBlank())
                throw new IllegalStateException("Falta la dirección del servicio '" + name + "' (framenote.services." + name + ")");
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
            factory.setReadTimeout(Duration.ofSeconds(15));
            return RestClient.builder()
                    .baseUrl(base)
                    .requestFactory(factory)
                    .defaultHeader(InternalTokenFilter.HEADER, properties.internal().token())
                    .build();
        });
    }
}
