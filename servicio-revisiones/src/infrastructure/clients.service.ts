import { Injectable, HttpException, HttpStatus } from '@nestjs/common';

export interface VersionInfo {
  versionId: string;
  projectId: string;
  version: number;
  durationMs: number;
  status: string;
  editable: boolean;
  latest: boolean;
  role: string | null;
}

export interface Member {
  accountId: string;
  role: string;
}

export interface LatestVersion {
  videoId: string;
  videoTitle: string;
  versionId: string;
  version: number;
}

@Injectable()
export class InternalClientsService {
  private readonly videosUrl = (process.env.VIDEOS_URL || 'http://servicio-videos:8083').replace(/\/+$/, '');
  private readonly espaciosUrl = (process.env.ESPACIOS_URL || 'http://servicio-espacios:8082').replace(/\/+$/, '');
  private readonly identidadUrl = (process.env.IDENTIDAD_URL || 'http://servicio-identidad:8081').replace(/\/+$/, '');
  private readonly notificacionesUrl = (process.env.NOTIFICACIONES_URL || 'http://servicio-notificaciones:8086').replace(/\/+$/, '');
  readonly internalToken = process.env.INTERNAL_TOKEN || 'dev-only-internal-token-0123456789';

  private async requestJson<T>(url: string, init: RequestInit = {}): Promise<T> {
    const res = await fetch(url, {
      ...init,
      headers: {
        'Content-Type': 'application/json',
        'X-Internal-Token': this.internalToken,
        ...(init.headers || {}),
      },
    });
    const text = await res.text();
    let parsed: any = null;
    try {
      parsed = text ? JSON.parse(text) : null;
    } catch {
      parsed = null;
    }
    if (!res.ok) {
      const msg = parsed?.error || parsed?.message || `Error interno (${res.status})`;
      throw new HttpException({ error: msg }, res.status as HttpStatus);
    }
    return parsed as T;
  }

  async versionContext(versionId: string, accountId: string): Promise<VersionInfo> {
    const qs = new URLSearchParams({ accountId }).toString();
    return this.requestJson<VersionInfo>(`${this.videosUrl}/internal/versions/${encodeURIComponent(versionId)}/context?${qs}`);
  }

  async members(projectId: string, accountId: string): Promise<Member[]> {
    const qs = new URLSearchParams({ accountId }).toString();
    const res = await this.requestJson<{ members?: Member[] }>(
      `${this.espaciosUrl}/internal/projects/${encodeURIComponent(projectId)}/context?${qs}`,
    );
    return res?.members ?? [];
  }

  async recordAudit(projectId: string, actorId: string, action: string): Promise<void> {
    try {
      await this.requestJson(`${this.espaciosUrl}/internal/projects/${encodeURIComponent(projectId)}/audit`, {
        method: 'POST',
        body: JSON.stringify({ actorId, action }),
      });
    } catch {
      // No bloquear la operación principal si la auditoría falla temporalmente.
    }
  }

  async latestVersions(projectId: string): Promise<LatestVersion[]> {
    const res = await this.requestJson<LatestVersion[]>(
      `${this.videosUrl}/internal/projects/${encodeURIComponent(projectId)}/latest-versions`,
    );
    return Array.isArray(res) ? res : [];
  }

  async lookupNames(ids: string[]): Promise<Record<string, string>> {
    const distinct = Array.from(new Set(ids.filter(Boolean)));
    if (distinct.length === 0) return {};
    try {
      const found = await this.requestJson<Array<{ id: string; name: string }>>(
        `${this.identidadUrl}/internal/accounts/lookup`,
        {
          method: 'POST',
          body: JSON.stringify({ ids: distinct }),
        },
      );
      const map: Record<string, string> = {};
      if (Array.isArray(found)) {
        for (const acc of found) {
          if (acc?.id) map[acc.id] = acc.name || 'Cuenta';
        }
      }
      return map;
    } catch {
      return {};
    }
  }

  async notify(recipientIds: string[], message: string, link?: string): Promise<void> {
    const distinct = Array.from(new Set(recipientIds.filter(Boolean)));
    if (distinct.length === 0) return;
    try {
      await this.requestJson(`${this.notificacionesUrl}/internal/notifications`, {
        method: 'POST',
        body: JSON.stringify({ recipientIds: distinct, message, link }),
      });
    } catch {
      // Un aviso perdido no debe deshacer la operación principal.
    }
  }
}
