package com.framenote.application;

import static org.junit.jupiter.api.Assertions.*;

import com.framenote.application.Views.CaptureView;
import com.framenote.application.Views.CheckoutView;
import com.framenote.application.port.PaymentGateway;
import com.framenote.domain.*;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BillingServiceTest {
    private InMemory.Workspaces workspaces;
    private InMemory.Payments payments;
    private InMemory.MutableClock clock;
    private BillingService billing;
    private Workspace workspace;
    private String chargedAmount;
    private final AtomicInteger captures = new AtomicInteger();

    @BeforeEach
    void setUp() {
        workspaces = new InMemory.Workspaces();
        payments = new InMemory.Payments();
        InMemory.Memberships memberships = new InMemory.Memberships();
        InMemory.Accounts accounts = new InMemory.Accounts();
        clock = new InMemory.MutableClock(Instant.parse("2026-12-01T10:00:00Z"));

        Account owner = new Account();
        owner.id = "owner";
        owner.email = "owner@example.com";
        owner.name = "Owner";
        accounts.save(owner);
        workspace = new Workspace();
        workspace.ownerId = "owner";
        workspace.applyPlan(Plan.FREE, null);
        workspaces.save(workspace);
        Membership membership = new Membership();
        membership.workspaceId = workspace.id;
        membership.accountId = "owner";
        membership.role = "OWNER";
        memberships.save(membership);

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
        WorkspaceService access = new WorkspaceService(workspaces, memberships, new InMemory.Projects(), new InMemory.ProjectMembers());
        ApplicationSettings settings = new ApplicationSettings("http://localhost:3000", Duration.ofDays(30),
                Duration.ofMinutes(60), Duration.ofDays(7), Duration.ofHours(6));
        billing = new BillingService(access, workspaces, payments, accounts, gateway,
                new NotificationService(new InMemory.Notifications()), new InMemory.Mailbox(),
                new InMemory.ImmediateTransactions(), settings, clock);
    }

    @Test
    void captureUpgradesPlanOnlyOnce() {
        CheckoutView checkout = billing.checkout(workspace.id, "owner", "PRO");
        assertTrue(checkout.approvalUrl().startsWith("https://pay.example/"));
        assertEquals("FREE", workspace.plan, "iniciar el pago no cambia el plan");

        CaptureView captured = billing.capture(checkout.paymentId(), "owner");
        assertEquals(Payment.COMPLETED, captured.status());
        assertEquals("PRO", workspace.plan);
        assertEquals(Plan.PRO.maxStorageBytes(), workspace.maxBytes);
        Instant expiry = workspace.planExpiresAt;

        billing.capture(checkout.paymentId(), "owner");
        assertEquals(1, captures.get(), "un reintento no vuelve a capturar");
        assertEquals(expiry, workspace.planExpiresAt, "un reintento no extiende el plan");
    }

    @Test
    void mismatchedAmountIsRejected() {
        CheckoutView checkout = billing.checkout(workspace.id, "owner", "PRO");
        chargedAmount = "0.01";
        CaptureView captured = billing.capture(checkout.paymentId(), "owner");
        assertEquals(Payment.FAILED, captured.status());
        assertEquals("FREE", workspace.plan);
    }

    @Test
    void onlyOwnerCanPay() {
        assertThrows(ForbiddenException.class, () -> billing.checkout(workspace.id, "intruso", "PRO"));
        assertThrows(RuleViolationException.class, () -> billing.checkout(workspace.id, "owner", "FREE"));
    }

    @Test
    void expiredPlansReturnToFree() {
        billing.capture(billing.checkout(workspace.id, "owner", "STUDIO").paymentId(), "owner");
        assertEquals("STUDIO", workspace.plan);
        clock.now = clock.now.plus(Duration.ofDays(31));
        assertEquals(1, billing.expirePlans());
        assertEquals("FREE", workspace.plan);
        assertEquals(Plan.FREE.maxStorageBytes(), workspace.maxBytes);
        assertNull(workspace.planExpiresAt);
    }
}
