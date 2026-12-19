package com.framenote.gateway.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

/**
 * Único emisor de tokens JWT de toda la plataforma FrameNote.
 * Ningún microservicio interno conoce JWT_SECRET ni firma tokens.
 */
public class GatewayJwtIssuer {

    public record IssuedToken(String value, Instant expiresAt) {}

    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration ttl;
    private final Clock clock;

    public GatewayJwtIssuer(JwtEncoder encoder, String issuer, Duration ttl, Clock clock) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.ttl = ttl;
        this.clock = clock;
    }

    public IssuedToken issue(String accountId, String email, String name) {
        Instant now = clock.instant();
        Instant expires = now.plus(ttl);
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(accountId)
                .issuedAt(now)
                .expiresAt(expires);
        if (email != null && !email.isBlank()) {
            claims.claim("email", email);
        }
        if (name != null && !name.isBlank()) {
            claims.claim("name", name);
        }
        String value = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
        return new IssuedToken(value, expires);
    }
}
