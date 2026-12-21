import { Injectable } from '@nestjs/common';

export interface AccountSummary {
  id: string;
  name: string;
  email: string;
}

@Injectable()
export class InternalClientsService {
  readonly internalToken = process.env.INTERNAL_TOKEN || 'dev-only-internal-token-0123456789';
  readonly appUrl = (process.env.APP_URL || 'http://localhost:3000').replace(/\/+$/, '');
  private readonly identidadUrl = (process.env.IDENTIDAD_URL || 'http://servicio-identidad:8081').replace(/\/+$/, '');
  private readonly videosUrl = (process.env.VIDEOS_URL || 'http://servicio-videos:8083').replace(/\/+$/, '');
  private readonly revisionesUrl = (process.env.REVISIONES_URL || 'http://servicio-revisiones:8084').replace(/\/+$/, '');
  private readonly notificacionesUrl = (process.env.NOTIFICACIONES_URL || 'http://servicio-notificaciones:8086').replace(/\/+$/, '');

  private async requestJson<T>(url: string, init: RequestInit = {}): Promise<T | null> {
    const res = await fetch(url, {
      ...init,
      headers: {
        'Content-Type': 'application/json',
        'X-Internal-Token': this.internalToken,
        ...(init.headers || {}),
      },
    });
    if (!res.ok) return null;
    const text = await res.text();
    if (!text) return null;
    try {
      return JSON.parse(text) as T;
    } catch {
      return null;
    }
  }

  async lookupAccounts(ids: string[]): Promise<Record<string, AccountSummary>> {
    const distinct = Array.from(new Set(ids.filter(Boolean)));
    if (!distinct.length) return {};
    const list = await this.requestJson<AccountSummary[]>(`${this.identidadUrl}/internal/accounts/lookup`, {
      method: 'POST',
      body: JSON.stringify({ ids: distinct }),
    });
    const map: Record<string, AccountSummary> = {};
    if (Array.isArray(list)) {
      for (const acc of list) {
        if (acc?.id) map[acc.id] = acc;
      }
    }
    return map;
  }

  async accountName(id: string): Promise<string> {
    const map = await this.lookupAccounts([id]);
    return map[id]?.name || 'Cuenta';
  }

  async accountByEmail(email: string): Promise<AccountSummary | null> {
    return this.requestJson<AccountSummary>(`${this.identidadUrl}/internal/accounts/by-email`, {
      method: 'POST',
      body: JSON.stringify({ email }),
    });
  }

  async hasAvailableVersion(projectId: string): Promise<boolean> {
    const res = await this.requestJson<{ available?: boolean }>(
      `${this.videosUrl}/internal/projects/${encodeURIComponent(projectId)}/available-version`,
    );
    return Boolean(res?.available);
  }

  async removeProjectVideos(projectId: string): Promise<void> {
    await this.requestJson(`${this.videosUrl}/internal/projects/${encodeURIComponent(projectId)}/remove-content`, {
      method: 'POST',
      body: '{}',
    });
  }

  async unresolvedReviews(projectId: string): Promise<number> {
    const res = await this.requestJson<{ unresolved?: number }>(
      `${this.revisionesUrl}/internal/projects/${encodeURIComponent(projectId)}/review-summary`,
    );
    return Number(res?.unresolved || 0);
  }

  async notify(recipientIds: string[], message: string, link?: string): Promise<void> {
    const distinct = Array.from(new Set(recipientIds.filter(Boolean)));
    if (!distinct.length) return;
    try {
      await this.requestJson(`${this.notificacionesUrl}/internal/notifications`, {
        method: 'POST',
        body: JSON.stringify({ recipientIds: distinct, message, link }),
      });
    } catch {
      // Best-effort notification
    }
  }

  async email(to: string, subject: string, body: string): Promise<void> {
    try {
      await this.requestJson(`${this.notificacionesUrl}/internal/emails`, {
        method: 'POST',
        body: JSON.stringify({ to, subject, body }),
      });
    } catch {
      // Best-effort email
    }
  }
}
