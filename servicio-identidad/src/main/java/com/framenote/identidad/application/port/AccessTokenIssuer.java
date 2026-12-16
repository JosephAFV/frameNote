package com.framenote.identidad.application.port;

import com.framenote.identidad.domain.Account;
import java.time.Instant;

/** Emite el token de acceso de corta duración (JWT en el adaptador actual). */
public interface AccessTokenIssuer {
    IssuedToken issue(Account account);

    record IssuedToken(String value, Instant expiresAt) {}
}
