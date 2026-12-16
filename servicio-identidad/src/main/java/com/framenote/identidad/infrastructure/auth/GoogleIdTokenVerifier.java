package com.framenote.identidad.infrastructure.auth;

import com.framenote.identidad.application.port.ExternalIdentityVerifier;
import com.framenote.identidad.config.IdentidadProperties;
import com.framenote.common.domain.AuthenticationFailedException;
import java.util.List;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

/**
 * Verifica el ID token que entrega Google Identity Services en el navegador:
 * firma con las claves públicas de Google, emisor, audiencia (el Client ID) y vigencia.
 */
@Component
public class GoogleIdTokenVerifier implements ExternalIdentityVerifier {
    private static final String JWKS = "https://www.googleapis.com/oauth2/v3/certs";
    private static final List<String> ISSUERS = List.of("https://accounts.google.com", "accounts.google.com");

    private final String clientId;
    private volatile JwtDecoder decoder;

    public GoogleIdTokenVerifier(IdentidadProperties properties) {
        this.clientId = properties.google() == null ? null : properties.google().clientId();
    }

    @Override
    public boolean enabled() {
        return clientId != null && !clientId.isBlank();
    }

    @Override
    public ExternalIdentity verify(String credential) {
        if (credential == null || credential.isBlank()) throw new AuthenticationFailedException("Credencial de Google vacía");
        try {
            Jwt jwt = decoder().decode(credential);
            Object verified = jwt.getClaims().get("email_verified");
            boolean emailVerified = Boolean.TRUE.equals(verified) || "true".equals(String.valueOf(verified));
            return new ExternalIdentity(jwt.getSubject(), jwt.getClaimAsString("email"), emailVerified,
                    jwt.getClaimAsString("name"));
        } catch (JwtException error) {
            throw new AuthenticationFailedException("No se pudo verificar la cuenta de Google");
        }
    }

    private JwtDecoder decoder() {
        if (decoder == null) {
            synchronized (this) {
                if (decoder == null) {
                    NimbusJwtDecoder nimbus = NimbusJwtDecoder.withJwkSetUri(JWKS).build();
                    OAuth2TokenValidator<Jwt> issuer = token -> ISSUERS.contains(String.valueOf(token.getClaims().get("iss")))
                            ? OAuth2TokenValidatorResult.success()
                            : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Emisor inválido", null));
                    OAuth2TokenValidator<Jwt> audience = token -> token.getAudience() != null && token.getAudience().contains(clientId)
                            ? OAuth2TokenValidatorResult.success()
                            : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Audiencia inválida", null));
                    nimbus.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), issuer, audience));
                    decoder = nimbus;
                }
            }
        }
        return decoder;
    }
}
