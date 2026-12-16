package com.framenote.application;

import com.framenote.application.Views.*;
import com.framenote.application.port.*;
import com.framenote.application.port.PaymentGateway.CaptureResult;
import com.framenote.application.port.PaymentGateway.Checkout;
import com.framenote.application.port.PaymentGateway.CheckoutRequest;
import com.framenote.domain.*;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Suscripciones por periodos prepagados. Cada pago compra 30 días del plan elegido.
 * El navegador solo inicia el pago; la confirmación la decide la captura en el servidor.
 */
public class BillingService {
    private final WorkspaceService access;
    private final WorkspaceStore workspaces;
    private final PaymentStore payments;
    private final AccountStore accounts;
    private final PaymentGateway gateway;
    private final NotificationService notifications;
    private final EmailSender email;
    private final TransactionEvents transactions;
    private final ApplicationSettings settings;
    private final Clock clock;

    public BillingService(WorkspaceService access, WorkspaceStore workspaces, PaymentStore payments,
                          AccountStore accounts, PaymentGateway gateway, NotificationService notifications,
                          EmailSender email, TransactionEvents transactions, ApplicationSettings settings, Clock clock) {
        this.access = access;
        this.workspaces = workspaces;
        this.payments = payments;
        this.accounts = accounts;
        this.gateway = gateway;
        this.notifications = notifications;
        this.email = email;
        this.transactions = transactions;
        this.settings = settings;
        this.clock = clock;
    }

    public List<PlanView> plans() {
        return Arrays.stream(Plan.values()).map(BillingService::planView).toList();
    }

    public String provider() {
        return gateway.name();
    }

    public BillingOverview overview(String workspaceId, String user) {
        Workspace workspace = access.owner(workspaceId, user);
        List<PaymentView> history = payments.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .map(BillingService::paymentView)
                .toList();
        return new BillingOverview(workspaceId, WorkspaceService.usageOf(workspace), plans(), history, gateway.name());
    }

    public CheckoutView checkout(String workspaceId, String user, String planId) {
        access.owner(workspaceId, user);
        Plan plan = Plan.of(planId);
        if (!plan.isPaid()) throw new RuleViolationException("El plan Free no requiere pago");
        Payment payment = new Payment();
        payment.workspaceId = workspaceId;
        payment.accountId = user;
        payment.plan = plan.name();
        payment.amountCents = plan.priceCents();
        payment.currency = Plan.CURRENCY;
        payment.provider = gateway.name();
        payment.status = Payment.CREATED;
        String back = settings.appUrl() + "/?payment=" + payment.id;
        Checkout checkout = gateway.createCheckout(new CheckoutRequest(payment.id,
                "FrameNote " + plan.displayName() + " · " + Plan.BILLING_PERIOD_DAYS + " días",
                plan.priceDecimal(), Plan.CURRENCY, back, back + "&cancelled=1"));
        payment.providerOrderId = checkout.providerOrderId();
        payments.save(payment);
        return new CheckoutView(payment.id, checkout.approvalUrl(), gateway.name());
    }

    /** Captura un pago aprobado y extiende el plan. Repetir la llamada no vuelve a cobrar ni a extender. */
    public CaptureView capture(String paymentId, String user) {
        Payment payment = payments.lockById(paymentId).orElseThrow(NotFoundException::new);
        Workspace workspace = access.owner(payment.workspaceId, user);
        if (Payment.COMPLETED.equals(payment.status))
            return captureView(payment, workspace, "Pago ya confirmado");
        if (!Payment.CREATED.equals(payment.status))
            return captureView(payment, workspace, "Este pago no puede confirmarse (" + payment.status + ")");

        CaptureResult result = gateway.capture(payment.providerOrderId, payment.id);
        Plan plan = Plan.of(payment.plan);
        boolean amountMatches = result.completed()
                && Plan.CURRENCY.equalsIgnoreCase(result.currency())
                && new BigDecimal(result.amountDecimal()).compareTo(new BigDecimal(plan.priceDecimal())) == 0;
        if (!amountMatches) {
            payment.status = Payment.FAILED;
            payments.save(payment);
            return captureView(payment, workspace, result.completed()
                    ? "El importe cobrado no coincide con el plan. Contacta soporte."
                    : "El pago no se completó: " + result.detail());
        }
        Instant now = clock.instant();
        Workspace locked = workspaces.lockById(workspace.id).orElseThrow(NotFoundException::new);
        locked.extendPlan(plan, now);
        workspaces.save(locked);
        payment.status = Payment.COMPLETED;
        payment.completedAt = now;
        payments.save(payment);
        notifications.notify(user, "Pago confirmado: plan " + plan.displayName() + " activo hasta " + locked.planExpiresAt);
        accounts.findById(user).ifPresent(account -> transactions.afterCommit(() -> email.send(account.email,
                "Recibo de FrameNote · plan " + plan.displayName(),
                "Hola " + account.name + ",\n\nConfirmamos tu pago de " + plan.priceDecimal() + " " + Plan.CURRENCY
                        + " por " + Plan.BILLING_PERIOD_DAYS + " días del plan " + plan.displayName() + ".\n"
                        + "Referencia: " + payment.id + "\nVigente hasta: " + locked.planExpiresAt + "\n\n— FrameNote")));
        return captureView(payment, locked, "Pago confirmado. ¡Gracias!");
    }

    public CaptureView cancel(String paymentId, String user) {
        Payment payment = payments.lockById(paymentId).orElseThrow(NotFoundException::new);
        Workspace workspace = access.owner(payment.workspaceId, user);
        if (Payment.CREATED.equals(payment.status)) {
            payment.status = Payment.CANCELLED;
            payments.save(payment);
        }
        return captureView(payment, workspace, "Pago cancelado. No se realizó ningún cobro.");
    }

    /** Devuelve al plan Free los espacios cuyo periodo pagado terminó. Los archivos se conservan. */
    public int expirePlans() {
        Instant now = clock.instant();
        int count = 0;
        for (Workspace candidate : workspaces.findByPlanNotAndPlanExpiresAtBefore(Plan.FREE.name(), now)) {
            Workspace workspace = workspaces.lockById(candidate.id).orElse(null);
            if (workspace == null || !workspace.planExpired(now)) continue;
            String previous = workspace.currentPlan().displayName();
            workspace.applyPlan(Plan.FREE, null);
            workspaces.save(workspace);
            notifications.notify(workspace.ownerId, "Tu plan " + previous
                    + " venció. El espacio volvió al plan Free; tus videos se conservan.");
            accounts.findById(workspace.ownerId).ifPresent(account -> transactions.afterCommit(() -> email.send(
                    account.email, "Tu plan de FrameNote venció",
                    "Hola " + account.name + ",\n\nEl periodo del plan " + previous + " terminó y tu espacio volvió "
                            + "al plan Free. Tus videos se conservan, pero no podrás subir más mientras superes la cuota.\n\n"
                            + "Renueva aquí: " + settings.appUrl() + "/#/billing\n\n— FrameNote")));
            count++;
        }
        return count;
    }

    private static PlanView planView(Plan plan) {
        return new PlanView(plan.name(), plan.displayName(), plan.priceCents(), plan.priceDecimal(), Plan.CURRENCY,
                plan.maxStorageBytes(), plan.maxActiveProjects(), plan.maxFileBytes(), Plan.BILLING_PERIOD_DAYS);
    }

    private static PaymentView paymentView(Payment p) {
        return new PaymentView(p.id, p.plan, p.amountCents, p.currency, p.provider, p.status, p.createdAt, p.completedAt);
    }

    private static CaptureView captureView(Payment payment, Workspace workspace, String message) {
        return new CaptureView(payment.id, payment.status, workspace.plan, workspace.planExpiresAt, message);
    }
}
