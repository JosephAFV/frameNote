import { CommonModule } from '@angular/common';
import { Component, Input, OnInit, signal } from '@angular/core';
import { Router } from '@angular/router';
import { ApiService } from '../core/api.service';
import { AdDecision } from '../core/models';

@Component({
  selector: 'fn-ad-banner',
  standalone: true,
  imports: [CommonModule],
  template: `
    @if (decision(); as ad) {
      @if (ad.showAd && ad.creative) {
        <div class="ad-banner">
          <div>
            <div class="actions-row" style="margin-bottom: 4px;">
              <span class="badge primary">{{ ad.creative.badge }}</span>
              <span class="muted" style="font-size: 11px;">
                {{ ad.provider === 'GOOGLE_ADSENSE' ? 'Google AdSense Network' : 'FrameNote AdServer · Plan Free' }}
              </span>
            </div>
            <div style="font-weight: 700; font-size: 15px;">{{ ad.creative.title }}</div>
            <div class="muted" style="font-size: 13px;">{{ ad.creative.headline }}</div>
          </div>
          <div class="actions-row">
            <button class="btn primary sm" type="button" (click)="onAdClick(ad)">
              {{ ad.creative.ctaText }}
            </button>
            <button class="btn sm" type="button" (click)="goUpgrade()">Quitar anuncios</button>
          </div>
        </div>
      }
    }
  `
})
export class AdBannerComponent implements OnInit {
  @Input() workspaceId?: string;
  @Input() projectId?: string;

  readonly decision = signal<AdDecision | null>(null);

  constructor(private readonly api: ApiService, private readonly router: Router) {}

  async ngOnInit(): Promise<void> {
    try {
      const res = await this.api.getAdDecision('dashboard_banner', this.projectId, this.workspaceId);
      this.decision.set(res);
      if (res.showAd && res.creative) {
        await this.api.recordAdEvent({
          eventType: 'IMPRESSION',
          placement: 'dashboard_banner',
          campaignId: res.creative.id,
          provider: res.provider || 'FRAMENOTE_AD_SERVER'
        });
      }
    } catch {
      // Si servicio-anuncios no está disponible, no interrumpe la vista principal.
    }
  }

  async onAdClick(ad: AdDecision): Promise<void> {
    if (!ad.creative) return;
    try {
      await this.api.recordAdEvent({
        eventType: 'CLICKED',
        placement: 'dashboard_banner',
        campaignId: ad.creative.id,
        provider: ad.provider || 'FRAMENOTE_AD_SERVER'
      });
    } catch {}
    if (ad.creative.targetUrl.startsWith('#/')) {
      await this.router.navigateByUrl(ad.creative.targetUrl.slice(1));
    } else {
      window.open(ad.creative.targetUrl, '_blank', 'noopener');
    }
  }

  goUpgrade(): void {
    this.router.navigateByUrl('/billing');
  }
}
