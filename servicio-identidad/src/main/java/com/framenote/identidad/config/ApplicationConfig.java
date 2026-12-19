package com.framenote.identidad.config;

import com.framenote.common.internal.Notifier;
import com.framenote.identidad.application.AccountService;
import com.framenote.identidad.application.ApplicationSettings;
import com.framenote.identidad.application.AuthService;
import com.framenote.identidad.application.port.*;
import com.framenote.identidad.infrastructure.web.AuthRateLimitFilter;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Raíz de composición del servicio de cuentas/usuarios.
 * Este servicio NO conoce JWT ni JWT_SECRET: verifica credenciales y el API Gateway firma/valida los JWT.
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
                            OneTimeTokenStore oneTime, PasswordHasher hasher,
                            ExternalIdentityVerifier google, Notifier notifier, ApplicationSettings settings,
                            Clock clock) {
        return new AuthService(accounts, workspaces, refresh, oneTime, hasher, google, notifier, settings, clock);
    }
}
