import { CommonModule } from '@angular/common';
import { Component, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { ApiService } from '../core/api.service';
import { ToastService } from '../core/toast.service';

@Component({
  selector: 'fn-billing-page',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="page-header">
      <div>
        <div class="eyebrow">Suscripciones y Cuotas</div>
        <h1>Planes y Facturación</h1>
        <p>Actualiza a Pro o Studio para ampliar tu almacenamiento y eliminar todos los anuncios de Google IMA / AdSense.</p>
      </div>
    </div>

    @if (pendingPaymentId()) {
      <div class="card" style="margin-bottom: 18px; border-color: var(--primary);">
        <h3 style="margin-top: 0;">Confirmar pago de suscripción</h3>
        <p class="muted">Simulador de pasarela activo para demostración académica (idempotente entre pagos y espacios).</p>
        <div class="actions-row">
          <button class="btn primary" type="button" (click)="capturePending()">Confirmar pago ahora ✓</button>
          <button class="btn danger" type="button" (click)="cancelPending()">Cancelar orden</button>
        </div>
      </div>
    }

    @if (overview(); as ov) {
      <div class="card" style="margin-bottom: 18px;">
        <strong>Plan actual de tu espacio: </strong>
        <span class="badge primary">{{ ov.usage?.planName || ov.usage?.plan }}</span>
        @if (ov.usage?.plan !== 'FREE') {
          <span class="badge success" style="margin-left: 8px;">Libre de anuncios activo</span>
        }
      </div>

      <div class="grid-3" style="margin-bottom: 20px;">
        @for (plan of ov.plans; track plan.id) {
          <div class="card" [style.border-color]="ov.usage?.plan === plan.id ? 'var(--primary)' : 'var(--border)'">
            <div style="display: flex; justify-content: space-between;">
              <h3 style="margin: 0;">{{ plan.name }}</h3>
              <strong style="font-size: 20px;">{{ plan.price }}</strong>
            </div>
            <ul class="muted" style="padding-left: 18px; margin: 12px 0;">
              <li>Almacenamiento: {{ (plan.maxStorageBytes / 1073741824).toFixed(0) }} GB</li>
              <li>Proyectos activos: {{ plan.maxActiveProjects }}</li>
              <li>{{ plan.id === 'FREE' ? 'Incluye anuncios patrocinados' : '100% libre de anuncios (IMA/AdSense)' }}</li>
            </ul>
            @if (plan.id !== 'FREE') {
              <button class="btn primary block" type="button" (click)="checkout(plan.id)">
                {{ ov.usage?.plan === plan.id ? 'Extender 30 días' : ('Activar ' + plan.name) }}
              </button>
            }
          </div>
        }
      </div>

      @if (ov.payments?.length) {
        <div class="card">
          <h3 style="margin-top: 0;">Historial de pagos</h3>
          @for (pay of ov.payments; track pay.id) {
            <div style="display: flex; justify-content: space-between; padding: 8px 0; border-bottom: 1px solid var(--border);">
              <span>Plan <strong>{{ pay.plan }}</strong> ({{ pay.provider }})</span>
              <span class="badge" [class.success]="pay.status === 'COMPLETED'">{{ pay.status }}</span>
            </div>
          }
        </div>
      }
    }
  `
})
export class BillingPageComponent implements OnInit {
  readonly overview = signal<any>(null);
  readonly workspaceId = signal('');
  readonly pendingPaymentId = signal('');

  constructor(
    private readonly api: ApiService,
    private readonly route: ActivatedRoute,
    private readonly toasts: ToastService
  ) {}

  async ngOnInit(): Promise<void> {
    const spaces = await this.api.getWorkspaces();
    const own = spaces.find(s => s.role === 'OWNER') || spaces[0];
    if (!own) return;
    this.workspaceId.set(own.id);

    const paymentFromUrl = this.route.snapshot.queryParamMap.get('payment');
    if (paymentFromUrl) this.pendingPaymentId.set(paymentFromUrl);

    await this.reload();
  }

  async reload(): Promise<void> {
    if (!this.workspaceId()) return;
    this.overview.set(await this.api.getBillingOverview(this.workspaceId()));
  }

  async checkout(planId: string): Promise<void> {
    try {
      const res = await this.api.startCheckout(this.workspaceId(), planId);
      if (res.provider === 'paypal' && res.approvalUrl && res.approvalUrl.startsWith('http')) {
        window.location.href = res.approvalUrl;
        return;
      }
      this.pendingPaymentId.set(res.paymentId);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo iniciar el pago', 'error');
    }
  }

  async capturePending(): Promise<void> {
    const pid = this.pendingPaymentId();
    if (!pid) return;
    try {
      const res = await this.api.capturePayment(pid);
      this.pendingPaymentId.set('');
      this.toasts.show(res.message || 'Plan activado sin anuncios.', 'success');
      await this.reload();
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo capturar el pago', 'error');
    }
  }

  async cancelPending(): Promise<void> {
    const pid = this.pendingPaymentId();
    if (!pid) return;
    await this.api.cancelPayment(pid);
    this.pendingPaymentId.set('');
    await this.reload();
  }
}
