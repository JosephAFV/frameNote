import { CommonModule } from '@angular/common';
import { Component, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { AdCampaign } from '../core/models';
import { ToastService } from '../core/toast.service';

@Component({
  selector: 'fn-ads-page',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-header">
      <div>
        <div class="eyebrow">Node.js · Express · MongoDB Atlas · Redis · Google IMA SDK (VAST 3.0)</div>
        <h1>Consola de Monetización y Servidor de Anuncios</h1>
        <p>Métricas de ingresos publicitarios en tiempo real para cuentas Free (usuarios Pro y Studio están libres de anuncios).</p>
      </div>
      <a class="btn sm" href="/api/ads/vast.xml" target="_blank">Ver XML VAST 3.0 ↗</a>
    </div>

    @if (metrics(); as m) {
      <div class="grid-4" style="margin-bottom: 18px;">
        <div class="kpi-card">
          <div class="label">Impresiones de Banner</div>
          <div class="value">{{ m.impressions }}</div>
        </div>
        <div class="kpi-card">
          <div class="label">Pre-Rolls Video (IMA)</div>
          <div class="value">{{ m.videoStarts }}</div>
        </div>
        <div class="kpi-card">
          <div class="label">Clics / CTR</div>
          <div class="value">{{ m.clicks }} <span class="muted" style="font-size: 14px;">({{ m.ctrPercent }}%)</span></div>
        </div>
        <div class="kpi-card">
          <div class="label">Ingreso Estimado (USD)</div>
          <div class="value" style="color: var(--success);">\${{ m.estimatedRevenueUsd }}</div>
        </div>
      </div>
    }

    <div class="grid-2">
      <div class="card">
        <h3 style="margin-top: 0;">Registrar nueva campaña patrocinada</h3>
        <form (ngSubmit)="createCampaign()">
          <div class="field"><label>Anunciante / Marca *</label><input class="input" name="sp" [(ngModel)]="sponsor" required placeholder="Ej. Sony Professional"></div>
          <div class="field"><label>Título del anuncio *</label><input class="input" name="ti" [(ngModel)]="title" required placeholder="Ej. Nueva Sony FX30 Cinema Line"></div>
          <div class="field"><label>Mensaje publicitario *</label><input class="input" name="hl" [(ngModel)]="headline" required placeholder="Sensor Super 35mm 4K 120fps con S-Log3."></div>
          <div class="grid-2">
            <div class="field"><label>Texto botón CTA</label><input class="input" name="cta" [(ngModel)]="ctaText"></div>
            <div class="field"><label>URL destino *</label><input class="input" name="url" [(ngModel)]="targetUrl" required></div>
          </div>
          <button class="btn primary" type="submit">Publicar campaña en MongoDB Atlas</button>
        </form>
      </div>

      <div class="card">
        <h3 style="margin-top: 0;">Campañas activas ({{ campaigns().length }})</h3>
        @for (c of campaigns(); track c.id) {
          <div style="padding: 10px 0; border-bottom: 1px solid var(--border);">
            <div style="display: flex; justify-content: space-between;">
              <strong>{{ c.title }}</strong>
              <span class="badge info">{{ c.sponsor }}</span>
            </div>
            <div class="muted" style="font-size: 12px; margin-top: 4px;">{{ c.headline }}</div>
          </div>
        }
      </div>
    </div>
  `
})
export class AdsMonetizationPageComponent implements OnInit {
  readonly metrics = signal<any>(null);
  readonly campaigns = signal<AdCampaign[]>([]);

  sponsor = '';
  title = '';
  headline = '';
  ctaText = 'Conocer más';
  targetUrl = 'https://pro.sony';

  constructor(private readonly api: ApiService, private readonly toasts: ToastService) {}

  async ngOnInit(): Promise<void> {
    await this.reload();
  }

  async reload(): Promise<void> {
    try {
      const [m, c] = await Promise.all([this.api.getAdMetrics(), this.api.getAdCampaigns()]);
      this.metrics.set(m);
      this.campaigns.set(c);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'Error al cargar métricas publicitarias', 'error');
    }
  }

  async createCampaign(): Promise<void> {
    try {
      await this.api.createAdCampaign({
        sponsor: this.sponsor,
        title: this.title,
        headline: this.headline,
        ctaText: this.ctaText,
        targetUrl: this.targetUrl,
        placement: 'both'
      });
      this.sponsor = '';
      this.title = '';
      this.headline = '';
      this.toasts.show('Campaña creada en MongoDB Atlas.', 'success');
      await this.reload();
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo crear la campaña', 'error');
    }
  }
}
