package com.framenote.identidad.config;

import com.framenote.common.CommonProperties;
import com.framenote.common.internal.Notifier;
import com.framenote.identidad.application.AccountService;
import com.framenote.identidad.application.ApplicationSettings;
import com.framenote.identidad.application.AuthService;
import com.framenote.identidad.application.port.*;
import com.framenote.identidad.infrastructure.web.AuthRateLimitFilter;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Raíz de composición del servicio de identidad: conecta los casos de uso (que no conocen Spring)
 * con los adaptadores de infraestructura.
 */
@Configuration
@EnableConfigurationProperties(IdentidadProperties.class)
public class ApplicationConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ApplicationSettings applicationSettings(IdentidadProperties p) {
        return new ApplicationSettings(p.appUrl(), p.session().refreshTtl(), p.passwordResetTtl());
    }

    /** Solo este servicio firma tokens; los demás únicamente los verifican. */
    @Bean
    JwtEncoder jwtEncoder(CommonProperties properties) {
        byte[] secret = properties.jwt().secret().getBytes(StandardCharsets.UTF_8);
        return new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(secret));
    }

    @Bean
    FilterRegistrationBean<AuthRateLimitFilter> authRateLimit(IdentidadProperties p) {
        FilterRegistrationBean<AuthRateLimitFilter> registration =
                new FilterRegistrationBean<>(new AuthRateLimitFilter(p.rateLimit().authPerMinute()));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    AccountService accountService(AccountStore accounts, PasswordHasher hasher) {
        return new AccountService(accounts, hasher);
    }

    @Bean
    AuthService authService(AccountStore accounts, WorkspaceProvisioner workspaces, RefreshTokenStore refresh,
                            OneTimeTokenStore oneTime, PasswordHasher hasher, AccessTokenIssuer issuer,
                            ExternalIdentityVerifier google, Notifier notifier, ApplicationSettings settings,
                            Clock clock) {
        return new AuthService(accounts, workspaces, refresh, oneTime, hasher, issuer, google, notifier, settings, clock);
    }
}
