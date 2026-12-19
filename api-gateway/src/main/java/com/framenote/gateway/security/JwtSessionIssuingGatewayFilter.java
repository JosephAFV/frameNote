package com.framenote.gateway.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.reactivestreams.Publisher;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.NettyWriteResponseFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Intercepta las respuestas exitosas de apertura/renovación de sesión del servicio de cuentas
 * (/api/auth/register, /login, /google, /refresh y /api/me/password) y firma el JWT directamente en el API Gateway.
 */
public class JwtSessionIssuingGatewayFilter implements GlobalFilter, Ordered {

    private static final TypeReference<LinkedHashMap<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final GatewayJwtIssuer jwtIssuer;
    private final ObjectMapper objectMapper;
    private final List<RouteRule> sessionRoutes;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    private record RouteRule(String method, String pattern) {}

    public JwtSessionIssuingGatewayFilter(GatewayJwtIssuer jwtIssuer, ObjectMapper objectMapper, List<String> paths) {
        this.jwtIssuer = jwtIssuer;
        this.objectMapper = objectMapper;
        this.sessionRoutes = paths.stream().map(JwtSessionIssuingGatewayFilter::parseRule).toList();
    }

    private static RouteRule parseRule(String entry) {
        String[] parts = entry.trim().split("\\s+", 2);
        return parts.length == 2
                ? new RouteRule(parts[0].toUpperCase(), parts[1].trim())
                : new RouteRule(null, parts[0]);
    }

    @Override
    public int getOrder() {
        // Debe ejecutarse justo antes de que Netty escriba la respuesta al cliente.
        return NettyWriteResponseFilter.WRITE_RESPONSE_FILTER_ORDER - 1;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        HttpMethod method = exchange.getRequest().getMethod();
        String path = exchange.getRequest().getURI().getPath();
        if (!matchesSessionRoute(method, path)) {
            return chain.filter(exchange);
        }

        ServerHttpResponse originalResponse = exchange.getResponse();
        DataBufferFactory bufferFactory = originalResponse.bufferFactory();

        ServerHttpResponseDecorator decoratedResponse = new ServerHttpResponseDecorator(originalResponse) {
            @Override
            public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
                HttpStatusCode status = getStatusCode();
                if (status == null || !status.is2xxSuccessful()) {
                    return super.writeWith(body);
                }
                return DataBufferUtils.join(Flux.from(body))
                        .flatMap(dataBuffer -> {
                            byte[] content = new byte[dataBuffer.readableByteCount()];
                            dataBuffer.read(content);
                            DataBufferUtils.release(dataBuffer);

                            byte[] enriched = attachSignedJwtIfSession(content);
                            getHeaders().setContentLength(enriched.length);
                            getHeaders().remove(HttpHeaders.TRANSFER_ENCODING);
                            return super.writeWith(Mono.just(bufferFactory.wrap(enriched)));
                        });
            }

            @Override
            public Mono<Void> writeAndFlushWith(Publisher<? extends Publisher<? extends DataBuffer>> body) {
                return writeWith(Flux.from(body).flatMapSequential(p -> p));
            }
        };

        return chain.filter(exchange.mutate().response(decoratedResponse).build());
    }

    private byte[] attachSignedJwtIfSession(byte[] rawBody) {
        try {
            Map<String, Object> payload = objectMapper.readValue(rawBody, MAP_TYPE);
            Object accountIdObj = payload.get("accountId");
            if (!(accountIdObj instanceof String accountId) || accountId.isBlank() || payload.containsKey("token")) {
                return rawBody;
            }
            String email = payload.get("email") instanceof String e ? e : null;
            String name = payload.get("name") instanceof String n ? n : null;

            GatewayJwtIssuer.IssuedToken issued = jwtIssuer.issue(accountId, email, name);

            LinkedHashMap<String, Object> responseBody = new LinkedHashMap<>();
            responseBody.put("token", issued.value());
            responseBody.put("expiresAt", issued.expiresAt().toString());
            responseBody.put("accountId", accountId);
            payload.forEach((key, value) -> {
                if (!"accountId".equals(key) && !"email".equals(key) && !"name".equals(key)) {
                    responseBody.put(key, value);
                }
            });
            return objectMapper.writeValueAsString(responseBody).getBytes(StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return rawBody;
        }
    }

    private boolean matchesSessionRoute(HttpMethod method, String path) {
        String methodName = method != null ? method.name() : "";
        for (RouteRule rule : sessionRoutes) {
            boolean methodMatches = rule.method() == null || rule.method().equals(methodName);
            if (methodMatches && pathMatcher.match(rule.pattern(), path)) {
                return true;
            }
        }
        return false;
    }
}
