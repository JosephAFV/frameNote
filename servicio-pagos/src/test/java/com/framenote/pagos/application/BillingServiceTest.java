package com.framenote.pagos.application;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.common.domain.*;
import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.Notifier;
import com.framenote.pagos.application.Views.CaptureView;
import com.framenote.pagos.application.Views.CheckoutView;
import com.framenote.pagos.application.port.*;
import com.framenote.pagos.domain.Payment;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pagos con la pasarela y el servicio de espacios sustituidos por dobles en memoria. */
class BillingServiceTest {
    final Map<String, Payment> rows = new LinkedHashMap<>();
    final AtomicInteger captures = new AtomicInteger();
    final List<String> appliedPayments = new ArrayList<>();
    String plan = "FREE";
    Instant expiresAt;
    String chargedAmount;
    boolean espaciosDown;
    BillingService billing;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        PaymentStore payments = new PaymentStore() {
            public Optional<Payment> findById(String id) { return Optional.ofNullable(rows.get(id)); }
            public Optional<Payment> lockById(String id) { return findById(id); }
            public List<Payment> findByWorkspaceIdOrderByCreatedAtDesc(String w) {
                return rows.values().stream().filter(p -> w.equals(p.workspaceId)).toList();
            }
            public List<Payment> findByStatus(String s) { return rows.values().stream().filter(p -> s.equals(p.status)).toList(); }
            public <S extends Payment> S save(S p) { rows.put(p.id, p); return p; }
        };
        WorkspacePlans workspaces = new WorkspacePlans() {
            public OwnerWorkspace owner(String workspaceId, String accountId) {
                if (!"owner".equals(accountId)) throw new ForbiddenException("Solo el propietario");
                return new OwnerWorkspace(workspaceId, "Espacio", "owner",
                        new Usage(plan, plan, expiresAt, 0, 0, 0, 0));
            }
            public PlanState extend(String workspaceId, String newPlan, String paymentId) {
                if (espaciosDown) throw new ServiceUnavailableException("espacios no responde");
                if (!appliedPayments.contains(paymentId)) {
                    appliedPayments.add(paymentId);
                    plan = newPlan;
                    expiresAt = (expiresAt == null ? clock.instant() : expiresAt).plus(Duration.ofDays(30));
                }
                return new PlanState(workspaceId, plan, expiresAt);
            }
        };
        PaymentGateway gateway = new PaymentGateway() {
            public String name() { return "fake"; }
            public Checkout createCheckout(CheckoutRequest r) {
                chargedAmount = r.amountDecimal();
                return new Checkout("ORDER-" + r.paymentId(), "https://pay.example/" + r.paymentId());
            }
            public CaptureResult capture(String orderId, String paymentId) {
                captures.incrementAndGet();
                return new CaptureResult(true, chargedAmount, "USD", "ok");
            }
        };
        Notifier notifier = new Notifier() {
            public void notify(Collection<String> ids, String message) { }
            public void email(String to, String subject, String body) { }
        };
        AccountDirectory directory = new AccountDirectory() {
            public Map<String, AccountSummary> byIds(Collection<String> ids) { return Map.of(); }
            public Optional<AccountSummary> byEmail(String email) { return Optional.empty(); }
        };
        billing = new BillingService(workspaces, payments, directory, gateway, notifier,
                new ApplicationSettings("http://localhost:3000"), clock);
    }

    @Test
    void captureUpgradesPlanOnlyOnce() {
        CheckoutView checkout = billing.checkout("w1", "owner", "PRO");
        assertTrue(checkout.approvalUrl().startsWith("https://pay.example/"));
        assertEquals("FREE", plan, "iniciar el pago no cambia el plan");

        CaptureView captured = billing.capture(checkout.paymentId(), "owner");
        assertEquals(Payment.COMPLETED, captured.status());
        assertEquals("PRO", captured.plan());
        Instant expiry = expiresAt;

        billing.capture(checkout.paymentId(), "owner");
        assertEquals(1, captures.get(), "un reintento no vuelve a capturar");
        assertEquals(expiry, expiresAt, "un reintento no extiende el plan");
    }

    @Test
    void chargedPaymentIsActivatedWhenEspaciosComesBack() {
        CheckoutView checkout = billing.checkout("w1", "owner", "STUDIO");
        espaciosDown = true;
        assertEquals(Payment.CAPTURED, billing.capture(checkout.paymentId(), "owner").status());
        assertEquals("FREE", plan);
        assertEquals(0, billing.retryPendingActivations());

        espaciosDown = false;
        assertEquals(1, billing.retryPendingActivations());
        assertEquals("STUDIO", plan);
        assertEquals(Payment.COMPLETED, rows.get(checkout.paymentId()).status);
        assertEquals(1, captures.get(), "nunca se cobra dos veces");
    }

    @Test
    void mismatchedAmountIsRejected() {
        CheckoutView checkout = billing.checkout("w1", "owner", "PRO");
        chargedAmount = "0.01";
        assertEquals(Payment.FAILED, billing.capture(checkout.paymentId(), "owner").status());
        assertEquals("FREE", plan);
    }

    @Test
    void onlyOwnerCanPay() {
        assertThrows(ForbiddenException.class, () -> billing.checkout("w1", "intruso", "PRO"));
        assertThrows(RuleViolationException.class, () -> billing.checkout("w1", "owner", "FREE"));
    }
}
