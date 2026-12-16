package com.framenote.pagos.api;

import com.framenote.pagos.application.BillingService;
import com.framenote.pagos.application.Views.*;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class BillingController {
    private final BillingService billing;

    public BillingController(BillingService billing) {
        this.billing = billing;
    }

    public record CheckoutRequest(String plan) {}

    @GetMapping("/billing/plans")
    public List<PlanView> plans() {
        return billing.plans();
    }

    @GetMapping("/workspaces/{wid}/billing")
    public BillingOverview overview(@PathVariable String wid, @AuthenticationPrincipal Jwt jwt) {
        return billing.overview(wid, jwt.getSubject());
    }

    @PostMapping("/workspaces/{wid}/billing/checkout")
    public CheckoutView checkout(@PathVariable String wid, @RequestBody CheckoutRequest r, @AuthenticationPrincipal Jwt jwt) {
        return billing.checkout(wid, jwt.getSubject(), r.plan());
    }

    @PostMapping("/billing/payments/{id}/capture")
    public CaptureView capture(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return billing.capture(id, jwt.getSubject());
    }

    @PostMapping("/billing/payments/{id}/cancel")
    public CaptureView cancel(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return billing.cancel(id, jwt.getSubject());
    }
}
