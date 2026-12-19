package com.framenote.pagos.api;

import com.framenote.common.security.GatewayHeaders;
import com.framenote.pagos.application.BillingService;
import com.framenote.pagos.application.Views.*;
import java.util.List;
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
    public BillingOverview overview(@PathVariable String wid,
                                    @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return billing.overview(wid, accountId);
    }

    @PostMapping("/workspaces/{wid}/billing/checkout")
    public CheckoutView checkout(@PathVariable String wid, @RequestBody CheckoutRequest r,
                                 @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return billing.checkout(wid, accountId, r.plan());
    }

    @PostMapping("/billing/payments/{id}/capture")
    public CaptureView capture(@PathVariable String id,
                               @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return billing.capture(id, accountId);
    }

    @PostMapping("/billing/payments/{id}/cancel")
    public CaptureView cancel(@PathVariable String id,
                              @RequestHeader(GatewayHeaders.ACCOUNT_ID) String accountId) {
        return billing.cancel(id, accountId);
    }
}
