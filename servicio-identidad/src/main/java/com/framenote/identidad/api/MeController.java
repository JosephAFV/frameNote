package com.framenote.identidad.api;

import com.framenote.identidad.application.AccountService;
import com.framenote.identidad.application.AuthService;
import com.framenote.identidad.application.Views.Profile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me")
public class MeController {
    private final AccountService accounts;
    private final AuthService auth;
    private final SessionCookies cookies;

    public MeController(AccountService accounts, AuthService auth, SessionCookies cookies) {
        this.accounts = accounts;
        this.auth = auth;
        this.cookies = cookies;
    }

    public record Rename(@NotBlank String name) {}
    public record ChangePassword(String currentPassword, @NotBlank String newPassword) {}

    @GetMapping
    public Profile me(@AuthenticationPrincipal Jwt jwt) {
        return accounts.profile(jwt.getSubject());
    }

    @PatchMapping
    public Profile rename(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Rename r) {
        return accounts.rename(jwt.getSubject(), r.name());
    }

    /** Cambia la contraseña, cierra las demás sesiones y entrega una sesión nueva a este navegador. */
    @PostMapping("/password")
    public ResponseEntity<Map<String, Object>> password(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangePassword r) {
        accounts.changePassword(jwt.getSubject(), r.currentPassword(), r.newPassword());
        return cookies.respond(auth.restartSessions(jwt.getSubject()));
    }
}
