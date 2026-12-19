package com.framenote.gateway.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Arrays;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

/**
 * Configura toda la seguridad JWT de FrameNote únicamente dentro del API Gateway:
 * emisión/firma (HS256), decodificación reactiva y filtros globales de acceso.
 */
@Configuration
@EnableConfigurationProperties(GatewayAuthProperties.class)
public class GatewaySecurityConfig {
    private static final String DEV_SECRET_MARKER = "dev-only";

    public GatewaySecurityConfig(GatewayAuthProperties properties, Environment env) {
        String secret = properties.jwt() == null ? null : properties.jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET en api-gateway debe tener al menos 32 caracteres");
        }
        if (Arrays.asList(env.getActiveProfiles()).contains("prod") && secret.contains(DEV_SECRET_MARKER)) {
            throw new IllegalStateException("En producción configura un JWT_SECRET propio en api-gateway");
        }
    }

    @Bean
    Clock gatewayClock() {
        return Clock.systemUTC();
    }

    @Bean
    GatewayJwtIssuer gatewayJwtIssuer(GatewayAuthProperties properties, Clock gatewayClock) {
        byte[] secret = properties.jwt().secret().getBytes(StandardCharsets.UTF_8);
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(secret));
        return new GatewayJwtIssuer(encoder, properties.jwt().issuer(), properties.jwt().accessTtl(), gatewayClock);
    }

    @Bean
    ReactiveJwtDecoder reactiveJwtDecoder(GatewayAuthProperties properties) {
        byte[] secret = properties.jwt().secret().getBytes(StandardCharsets.UTF_8);
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                .withSecretKey(new SecretKeySpec(secret, "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.jwt().issuer()));
        return decoder;
    }

    @Bean
    JwtAuthenticationGatewayFilter jwtAuthenticationGatewayFilter(
            ReactiveJwtDecoder jwtDecoder,
            GatewayAuthProperties properties) {
        return new JwtAuthenticationGatewayFilter(jwtDecoder, properties.publicPaths());
    }

    @Bean
    JwtSessionIssuingGatewayFilter jwtSessionIssuingGatewayFilter(
            GatewayJwtIssuer jwtIssuer,
            ObjectMapper objectMapper,
            GatewayAuthProperties properties) {
        return new JwtSessionIssuingGatewayFilter(jwtIssuer, objectMapper, properties.sessionIssuingPaths());
    }
}
