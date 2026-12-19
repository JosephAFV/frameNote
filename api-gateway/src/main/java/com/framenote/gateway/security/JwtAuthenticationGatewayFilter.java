package com.framenote.gateway.security;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Filtro global que centraliza la autenticación JWT en el API Gateway.
 *
 * <p>Responsabilidades:
 * <ol>
 *   <li>Elimina encabezados internos (X-Account-*, X-Internal-Token) enviados desde internet para evitar suplantación.</li>
 *   <li>Bloquea cualquier intento externo de acceder a rutas /internal/**.</li>
 *   <li>Permite el paso libre de preflights CORS (OPTIONS), endpoints de salud/Swagger y rutas públicas configuradas.</li>
 *   <li>Valida firma HS256, expiración y emisor del JWT en todas las demás rutas /api/**.</li>
 *   <li>Inyecta la identidad verificada (X-Account-Id, X-Account-Email, X-Account-Name) hacia los microservicios
 *       en cualquier lenguaje (Java, Node.js, Python).</li>
 * </ol>
 */
public class JwtAuthenticationGatewayFilter implements GlobalFilter, Ordered {

    public static final String HEADER_ACCOUNT_ID = "X-Account-Id";
    public static final String HEADER_ACCOUNT_EMAIL = "X-Account-Email";
    public static final String HEADER_ACCOUNT_NAME = "X-Account-Name";
    private static final String HEADER_INTERNAL_TOKEN = "X-Internal-Token";
    private static final String BEARER_PREFIX = "Bearer ";

    private final ReactiveJwtDecoder jwtDecoder;
    private final List<PublicRule> publicRules;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    private record PublicRule(String method, String pattern) {}

    public JwtAuthenticationGatewayFilter(ReactiveJwtDecoder jwtDecoder, List<String> publicPaths) {
        this.jwtDecoder = jwtDecoder;
        this.publicRules = publicPaths.stream().map(JwtAuthenticationGatewayFilter::parseRule).toList();
    }

    private static PublicRule parseRule(String entry) {
        String[] parts = entry.trim().split("\\s+", 2);
        if (parts.length == 2) {
            return new PublicRule(parts[0].toUpperCase(), parts[1].trim());
        }
        return new PublicRule(null, parts[0]);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest cleanRequest = stripUntrustedHeaders(exchange.getRequest());
        ServerWebExchange cleanExchange = exchange.mutate().request(cleanRequest).build();

        String path = cleanRequest.getURI().getPath();
        HttpMethod method = cleanRequest.getMethod();

        if (HttpMethod.OPTIONS.equals(method)) {
            return chain.filter(cleanExchange);
        }

        if (pathMatcher.match("/internal/**", path)) {
            return reject(cleanExchange, HttpStatus.FORBIDDEN, "FORBIDDEN", "Ruta interna no accesible externamente");
        }

        if (!path.startsWith("/api/") || isPublic(method, path)) {
            return chain.filter(cleanExchange);
        }

        String authHeader = cleanRequest.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            return reject(cleanExchange, HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED",
                    "Autenticación requerida en el API Gateway");
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            return reject(cleanExchange, HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED",
                    "Token de acceso vacío");
        }

        return jwtDecoder.decode(token)
                .flatMap(jwt -> {
                    String subject = jwt.getSubject();
                    if (subject == null || subject.isBlank()) {
                        return reject(cleanExchange, HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED",
                                "Token sin identificador de cuenta");
                    }
                    String email = jwt.getClaimAsString("email");
                    String name = jwt.getClaimAsString("name");

                    ServerHttpRequest authenticatedRequest = cleanRequest.mutate()
                            .headers(headers -> {
                                // Ningún microservicio interno recibe ni procesa el JWT: solo la identidad verificada.
                                headers.remove(HttpHeaders.AUTHORIZATION);
                                headers.set(HEADER_ACCOUNT_ID, subject);
                                if (email != null && !email.isBlank()) {
                                    headers.set(HEADER_ACCOUNT_EMAIL, email);
                                }
                                if (name != null && !name.isBlank()) {
                                    headers.set(HEADER_ACCOUNT_NAME, name);
                                }
                            })
                            .build();
                    return chain.filter(cleanExchange.mutate().request(authenticatedRequest).build());
                })
                .onErrorResume(JwtException.class, ex -> reject(cleanExchange, HttpStatus.UNAUTHORIZED,
                        "AUTHENTICATION_FAILED", "Token inválido o expirado"));
    }

    private ServerHttpRequest stripUntrustedHeaders(ServerHttpRequest request) {
        return request.mutate()
                .headers(headers -> {
                    headers.remove(HEADER_ACCOUNT_ID);
                    headers.remove(HEADER_ACCOUNT_EMAIL);
                    headers.remove(HEADER_ACCOUNT_NAME);
                    headers.remove(HEADER_INTERNAL_TOKEN);
                })
                .build();
    }

    private boolean isPublic(HttpMethod method, String path) {
        String methodName = method != null ? method.name() : "";
        for (PublicRule rule : publicRules) {
            boolean methodMatches = rule.method() == null || rule.method().equals(methodName);
            if (methodMatches && pathMatcher.match(rule.pattern(), path)) {
                return true;
            }
        }
        return false;
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        String json = "{\"error\":\"" + escapeJson(message) + "\",\"code\":\"" + escapeJson(code) + "\"}";
        DataBuffer buffer = response.bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
