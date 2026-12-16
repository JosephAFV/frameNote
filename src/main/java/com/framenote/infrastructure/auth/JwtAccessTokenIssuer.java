package com.framenote.infrastructure.auth;

import com.framenote.application.port.AccessTokenIssuer;
import com.framenote.config.FrameNoteProperties;
import com.framenote.domain.Account;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

/** Emite JWT HS256 de corta duración. El refresh token rotativo mantiene la sesión. */
@Component
public class JwtAccessTokenIssuer implements AccessTokenIssuer {
    private final JwtEncoder encoder;
    private final FrameNoteProperties.Jwt settings;

    public JwtAccessTokenIssuer(JwtEncoder encoder, FrameNoteProperties properties) {
        this.encoder = encoder;
        this.settings = properties.jwt();
    }

    @Override
    public IssuedToken issue(Account account) {
        Instant now = Instant.now();
        Instant expires = now.plus(settings.accessTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(settings.issuer())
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
