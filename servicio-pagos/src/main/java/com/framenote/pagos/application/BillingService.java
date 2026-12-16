package com.framenote.pagos.application;

import com.framenote.common.domain.*;
import com.framenote.common.internal.AccountDirectory;
import com.framenote.common.internal.AccountDirectory.AccountSummary;
import com.framenote.common.internal.Notifier;
import com.framenote.pagos.application.Views.*;
import com.framenote.pagos.application.port.*;
import com.framenote.pagos.application.port.PaymentGateway.CaptureResult;
import com.framenote.pagos.application.port.PaymentGateway.Checkout;
import com.framenote.pagos.application.port.PaymentGateway.CheckoutRequest;
import com.framenote.pagos.application.port.WorkspacePlans.PlanState;
import com.framenote.pagos.domain.Payment;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Suscripciones por periodos prepagados. Cada pago compra 30 días del plan elegido.
 * El navegador solo inicia el pago; la confirmación la decide la captura en el servidor.
 *
 * <p>Cobro y activación del plan viven en servicios distintos. Tras capturar, el pago queda CAPTURED y se
 * confirma; después se pide a espacios extender el plan (idempotente por pago). Si espacios no responde, el
 * pago sigue CAPTURED y una tarea periódica reintenta hasta dejarlo COMPLETED: nunca se cobra sin activar.
 */
public class BillingService {
    private static final Logger log = LoggerFactory.getLogger(BillingService.class);

    private final WorkspacePlans workspaces;
    private final PaymentStore payments;
    private final AccountDirectory directory;
    private final PaymentGateway gateway;
    private final Notifier notifier;
    private final ApplicationSettings settings;
    private final Clock clock;

    public BillingService(WorkspacePlans workspaces, PaymentStore payments, AccountDirectory directory,
                          PaymentGateway gateway, Notifier notifier, ApplicationSettings settings, Clock clock) {
        this.workspaces = workspaces;
        this.payments = payments;
        this.directory = directory;
        this.gateway = gateway;
        this.notifier = notifier;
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
        WorkspacePlans.OwnerWorkspace workspace = workspaces.owner(workspaceId, user);
        List<PaymentView> history = payments.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .map(BillingService::paymentView)
                .toList();
        return new BillingOverview(workspaceId, workspace.usage(), plans(), history, gateway.name());
    }

    public CheckoutView checkout(String workspaceId, String user, String planId) {
        workspaces.owner(workspaceId, user);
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
        WorkspacePlans.OwnerWorkspace workspace = workspaces.owner(payment.workspaceId, user);
        if (Payment.COMPLETED.equals(payment.status))
            return captureView(payment, workspace.usage().plan(), workspace.usage().planExpiresAt(), "Pago ya confirmado");
        if (Payment.CAPTURED.equals(payment.status)) return activate(payment);
        if (!Payment.CREATED.equals(payment.status))
            return captureView(payment, workspace.usage().plan(), workspace.usage().planExpiresAt(),
                    "Este pago no puede confirmarse (" + payment.status + ")");

        CaptureResult result = gateway.capture(payment.providerOrderId, payment.id);
        Plan plan = Plan.of(payment.plan);
        boolean amountMatches = result.completed()
                && Plan.CURRENCY.equalsIgnoreCase(result.currency())
                && new BigDecimal(result.amountDecimal()).compareTo(new BigDecimal(plan.priceDecimal())) == 0;
        if (!amountMatches) {
            payment.status = Payment.FAILED;
            payments.save(payment);
            return captureView(payment, workspace.usage().plan(), workspace.usage().planExpiresAt(), result.completed()
                    ? "El importe cobrado no coincide con el plan. Contacta soporte."
                    : "El pago no se completó: " + result.detail());
        }
        payment.status = Payment.CAPTURED;
        payments.save(payment);
        return activate(payment);
    }

    public CaptureView cancel(String paymentId, String user) {
        Payment payment = payments.lockById(paymentId).orElseThrow(NotFoundException::new);
        WorkspacePlans.OwnerWorkspace workspace = workspaces.owner(payment.workspaceId, user);
        if (Payment.CREATED.equals(payment.status)) {
            payment.status = Payment.CANCELLED;
            payments.save(payment);
        }
        return captureView(payment, workspace.usage().plan(), workspace.usage().planExpiresAt(),
                "Pago cancelado. No se realizó ningún cobro.");
    }

    /** Reintenta activar el plan de los pagos cobrados que quedaron pendientes. */
    public int retryPendingActivations() {
        int done = 0;
        for (Payment candidate : payments.findByStatus(Payment.CAPTURED)) {
            Payment payment = payments.lockById(candidate.id).orElse(null);
            if (payment == null || !Payment.CAPTURED.equals(payment.status)) continue;
            if (Payment.COMPLETED.equals(activate(payment).status())) done++;
        }
        return done;
    }

    /** Pide a espacios extender el plan; si no responde, deja el pago CAPTURED para reintentarlo. */
    private CaptureView activate(Payment payment) {
        Plan plan = Plan.of(payment.plan);
        PlanState state;
        try {
            state = workspaces.extend(payment.workspaceId, payment.plan, payment.id);
        } catch (ServiceUnavailableException error) {
            log.warn("Pago {} cobrado; la activación del plan se reintentará: {}", payment.id, error.getMessage());
            return captureView(payment, null, null,
                    "Pago recibido. Tu plan se activará en unos minutos; no se volverá a cobrar.");
        }
        Instant now = clock.instant();
        payment.status = Payment.COMPLETED;
        payment.completedAt = now;
        payments.save(payment);
        notifier.notify(payment.accountId, "Pago confirmado: plan " + plan.displayName() + " activo hasta " + state.planExpiresAt());
        AccountSummary account = directory.byIds(List.of(payment.accountId)).get(payment.accountId);
        if (account != null) notifier.email(account.email(), "Recibo de FrameNote · plan " + plan.displayName(),
                "Hola " + account.name() + ",\n\nConfirmamos tu pago de " + plan.priceDecimal() + " " + Plan.CURRENCY
                        + " por " + Plan.BILLING_PERIOD_DAYS + " días del plan " + plan.displayName() + ".\n"
                        + "Referencia: " + payment.id + "\nVigente hasta: " + state.planExpiresAt() + "\n\n— FrameNote");
        return captureView(payment, state.plan(), state.planExpiresAt(), "Pago confirmado. ¡Gracias!");
    }

    private static PlanView planView(Plan plan) {
        return new PlanView(plan.name(), plan.displayName(), plan.priceCents(), plan.priceDecimal(), Plan.CURRENCY,
                plan.maxStorageBytes(), plan.maxActiveProjects(), plan.maxFileBytes(), Plan.BILLING_PERIOD_DAYS);
    }

    private static PaymentView paymentView(Payment p) {
        return new PaymentView(p.id, p.plan, p.amountCents, p.currency, p.provider, p.status, p.createdAt, p.completedAt);
    }

    private static CaptureView captureView(Payment payment, String plan, Instant expiresAt, String message) {
        return new CaptureView(payment.id, payment.status, plan, expiresAt, message);
    }
}
