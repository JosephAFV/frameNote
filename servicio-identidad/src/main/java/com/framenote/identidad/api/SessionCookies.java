package com.framenote.identidad.api;

import com.framenote.identidad.application.Views.Session;
import com.framenote.identidad.config.IdentidadProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/** El refresh token viaja solo en una cookie HttpOnly; el JWT de acceso va en el cuerpo. */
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
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("token", session.accessToken());
        body.put("expiresAt", session.accessExpiresAt());
        body.put("accountId", session.accountId());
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
