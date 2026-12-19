package com.framenote.identidad.api;

import com.framenote.identidad.application.Views.Session;
import com.framenote.identidad.config.IdentidadProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Entrega el refresh token en una cookie HttpOnly y devuelve los datos básicos de la cuenta
 * para que el API Gateway firme el JWT de acceso en el borde.
 */
@Component
public class SessionCookies {
    public static final String NAME = "fn_refresh";
    private static final String PATH = "/api/auth";

    private final boolean secure;

    public SessionCookies(IdentidadProperties properties) {
        this.secure = properties.session().cookieSecure();
    }

    public ResponseEntity<Map<String, Object>> respond(Session session) {
        return respond(session, Map.of());
    }

    public ResponseEntity<Map<String, Object>> respond(Session session, Map<String, Object> extra) {
        long seconds = Math.max(0, Duration.between(Instant.now(), session.refreshExpiresAt()).getSeconds());
        ResponseCookie cookie = base(session.refreshToken()).maxAge(seconds).build();
        var body = new LinkedHashMap<String, Object>();
        body.put("accountId", session.accountId());
        body.put("email", session.email());
        body.put("name", session.name());
        body.putAll(extra);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie.toString()).body(body);
    }

    public ResponseEntity<Map<String, Object>> clear() {
        ResponseCookie cookie = base("").maxAge(0).build();
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie.toString()).body(Map.of("ok", true));
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(secure).sameSite("Strict").path(PATH);
    }
}
