package com.framenote.identidad.infrastructure.auth;

import com.framenote.identidad.application.port.AccessTokenIssuer;
import com.framenote.common.CommonProperties;
import com.framenote.identidad.config.IdentidadProperties;
import com.framenote.identidad.domain.Account;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

/** Emite JWT HS256 de corta duración. El refresh token rotativo mantiene la sesión. */
@Component
public class JwtAccessTokenIssuer implements AccessTokenIssuer {
    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration ttl;

    public JwtAccessTokenIssuer(JwtEncoder encoder, CommonProperties common, IdentidadProperties properties) {
        this.encoder = encoder;
        this.issuer = common.jwt().issuer();
        this.ttl = properties.accessTtl();
    }

    @Override
    public IssuedToken issue(Account account) {
        Instant now = Instant.now();
        Instant expires = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(account.id)
                .issuedAt(now)
                .expiresAt(expires)
                .claim("email", account.email)
                .claim("name", account.name)
                .build();
        String value = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new IssuedToken(value, expires);
    }
}
