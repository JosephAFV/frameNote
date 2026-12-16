package com.framenote.identidad.api;

import com.framenote.identidad.application.AccountService;
import com.framenote.identidad.application.Views.AccountSummary;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API interna: solo la usan los demás microservicios (requiere X-Internal-Token). */
@RestController
@RequestMapping("/internal/accounts")
public class InternalAccountController {
    private final AccountService accounts;

    public InternalAccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    public record Lookup(List<String> ids) {}

    public record ByEmail(String email) {}

    @PostMapping("/lookup")
    public List<AccountSummary> lookup(@RequestBody Lookup request) {
        return accounts.summaries(request.ids() == null ? List.of() : request.ids());
    }

    @PostMapping("/by-email")
    public AccountSummary byEmail(@RequestBody ByEmail request) {
        return accounts.byEmail(request.email());
    }
}
