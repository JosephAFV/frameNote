package com.framenote.api;

import com.framenote.application.AuthService;
import com.framenote.application.ProjectService;
import com.framenote.application.Views.Session;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final ProjectService projects;
    private final SessionCookies cookies;

    public AuthController(AuthService auth, ProjectService projects, SessionCookies cookies) {
        this.auth = auth;
        this.projects = projects;
        this.cookies = cookies;
    }

    public record Registration(@NotBlank String email, @NotBlank String name, @NotBlank String password, String invitation) {}
    public record Login(@NotBlank String email, @NotBlank String password, String invitation) {}
    public record GoogleLogin(@NotBlank String credential, String invitation) {}
    public record ForgotPassword(@NotBlank String email) {}
    public record ResetPassword(@NotBlank String token, @NotBlank String password) {}

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody Registration r) {
        Session session = auth.register(r.email(), r.password(), r.name());
        return respond(session, r.invitation());
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody Login r) {
        return respond(auth.login(r.email(), r.password()), r.invitation());
    }

    @PostMapping("/google")
    public ResponseEntity<Map<String, Object>> google(@Valid @RequestBody GoogleLogin r) {
        return respond(auth.loginWithGoogle(r.credential()), r.invitation());
    }

    @PostMapping("/refresh")
    public ResponseEntity<Map<String, Object>> refresh(@CookieValue(name = SessionCookies.NAME, required = false) String token) {
        return cookies.respond(auth.refresh(token));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(@CookieValue(name = SessionCookies.NAME, required = false) String token) {
        auth.logout(token);
        return cookies.clear();
    }

    @PostMapping("/password/forgot")
    public Map<String, Object> forgot(@Valid @RequestBody ForgotPassword r) {
        auth.requestPasswordReset(r.email());
        return Map.of("message", "Si el correo está registrado, recibirás un enlace para restablecer la contraseña.");
    }

    @PostMapping("/password/reset")
    public Map<String, Object> reset(@Valid @RequestBody ResetPassword r) {
        auth.resetPassword(r.token(), r.password());
        return Map.of("message", "Contraseña actualizada. Ya puedes iniciar sesión.");
    }

    /** Si el registro o el inicio de sesión vienen de un enlace de invitación, se acepta en el mismo paso. */
    private ResponseEntity<Map<String, Object>> respond(Session session, String invitation) {
        if (invitation == null || invitation.isBlank()) return cookies.respond(session);
        try {
            String projectId = projects.acceptInvitation(invitation, session.accountId()).project().id;
            return cookies.respond(session, Map.of("projectId", projectId));
        } catch (com.framenote.domain.DomainException error) {
            // La sesión ya es válida: se informa el problema de la invitación sin impedir el acceso.
            return cookies.respond(session, Map.of("invitationError", error.getMessage()));
        }
    }
}
