package com.framenote.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import reactor.core.publisher.Mono;

class JwtAuthenticationGatewayFilterTest {

    private static final String SECRET = "dev-only-secret-change-me-0123456789abcdefghijklmnopqrstuvwxyz";
    private static final String ISSUER = "framenote";

    private JwtAuthenticationGatewayFilter authFilter;
    private JwtSessionIssuingGatewayFilter issuingFilter;
    private GatewayJwtIssuer gatewayIssuer;
    private JwtEncoder rawEncoder;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        GatewayAuthProperties props = new GatewayAuthProperties(
                new GatewayAuthProperties.Jwt(SECRET, ISSUER, Duration.ofMinutes(15)),
                List.of(
                        "POST /api/auth/login",
                        "GET /api/config",
                        "GET /api/media/**",
                        "GET /api/billing/plans"),
                List.of(
                        "POST /api/auth/login",
                        "POST /api/auth/refresh",
                        "POST /api/me/password"));
        GatewaySecurityConfig securityConfig = new GatewaySecurityConfig(props, new MockEnvironment());
        Clock clock = securityConfig.gatewayClock();
        gatewayIssuer = securityConfig.gatewayJwtIssuer(props, clock);
        ReactiveJwtDecoder decoder = securityConfig.reactiveJwtDecoder(props);
        authFilter = securityConfig.jwtAuthenticationGatewayFilter(decoder, props);
        issuingFilter = securityConfig.jwtSessionIssuingGatewayFilter(gatewayIssuer, objectMapper, props);
        rawEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(SECRET.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void issuesSignedJwtAtGatewayOnLoginAndValidatesItOnSubsequentRequest() throws Exception {
        MockServerWebExchange loginExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/login").build());

        issuingFilter.filter(loginExchange, ex -> {
            ex.getResponse().setStatusCode(HttpStatus.OK);
            ex.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
            byte[] upstreamJson = "{\"accountId\":\"acc-777\",\"email\":\"joseph@framenote.com\",\"name\":\"Joseph\",\"projectId\":\"p-1\"}"
                    .getBytes(StandardCharsets.UTF_8);
            DataBuffer buf = ex.getResponse().bufferFactory().wrap(upstreamJson);
            return ex.getResponse().writeWith(Mono.just(buf));
        }).block();

        String loginResponse = loginExchange.getResponse().getBodyAsString().block();
        Map<String, Object> body = objectMapper.readValue(loginResponse, new TypeReference<>() {});
        assertThat(body).containsEntry("accountId", "acc-777").containsEntry("projectId", "p-1");
        assertThat(body).doesNotContainKeys("email", "name");
        String issuedJwt = (String) body.get("token");
        assertThat(issuedJwt).isNotBlank();
        assertThat((String) body.get("expiresAt")).isNotBlank();

        // Ahora usamos ese mismo JWT emitido por el Gateway para llamar a un endpoint protegido:
        MockServerWebExchange protectedExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + issuedJwt)
                        .header("X-Account-Id", "spoofed")
                        .build());
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();

        authFilter.filter(protectedExchange, ex -> {
            forwarded.set(ex.getRequest());
            return Mono.empty();
        }).block();

        assertThat(forwarded.get()).isNotNull();
        // Ningún microservicio recibe el header Authorization JWT: solo los headers verificados del Gateway.
        assertThat(forwarded.get().getHeaders().getFirst(HttpHeaders.AUTHORIZATION)).isNull();
        assertThat(forwarded.get().getHeaders().getFirst("X-Account-Id")).isEqualTo("acc-777");
        assertThat(forwarded.get().getHeaders().getFirst("X-Account-Email")).isEqualTo("joseph@framenote.com");
        assertThat(forwarded.get().getHeaders().getFirst("X-Account-Name")).isEqualTo("Joseph");
    }

    @Test
    void allowsPublicEndpointAndStripsSpoofedHeaders() {
        MockServerHttpRequest request = MockServerHttpRequest.post("/api/auth/login")
                .header("X-Account-Id", "attacker-id")
                .header("X-Internal-Token", "leaked")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();

        GatewayFilterChain chain = ex -> {
            forwarded.set(ex.getRequest());
            return Mono.empty();
        };

        authFilter.filter(exchange, chain).block();

        assertThat(forwarded.get()).isNotNull();
        assertThat(forwarded.get().getHeaders().getFirst("X-Account-Id")).isNull();
        assertThat(forwarded.get().getHeaders().getFirst("X-Internal-Token")).isNull();
    }

    @Test
    void rejectsProtectedEndpointWithoutBearerToken() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/projects").build());
        AtomicReference<Boolean> chainCalled = new AtomicReference<>(false);

        authFilter.filter(exchange, ex -> {
            chainCalled.set(true);
            return Mono.empty();
        }).block();

        assertThat(chainCalled.get()).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("AUTHENTICATION_FAILED");
    }

    @Test
    void rejectsExpiredJwt() {
        Instant past = Instant.now().minusSeconds(600);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject("acc-1")
                .issuedAt(past.minusSeconds(300))
                .expiresAt(past)
                .build();
        String expiredToken = rawEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/projects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken)
                        .build());
        AtomicReference<Boolean> chainCalled = new AtomicReference<>(false);

        authFilter.filter(exchange, ex -> {
            chainCalled.set(true);
            return Mono.empty();
        }).block();

        assertThat(chainCalled.get()).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void blocksExternalAccessToInternalPaths() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/internal/accounts/acc-1").build());

        authFilter.filter(exchange, ex -> Mono.empty()).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
