import { Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Profile } from './models';

@Injectable({ providedIn: 'root' })
export class AuthService {
  readonly token = signal<string | null>(sessionStorage.getItem('fn_jwt'));
  readonly profile = signal<Profile | null>(null);
  readonly unreadCount = signal<number>(0);
  readonly isPlatformAdmin = signal<boolean>(false);
  readonly publicConfig = signal<{ googleClientId: string; paymentsProvider: string; paypalMode: string }>({
    googleClientId: '',
    paymentsProvider: 'simulated',
    paypalMode: 'sandbox'
  });

  private refreshingPromise: Promise<boolean> | null = null;

  constructor(private readonly router: Router) {}

  setToken(jwt: string | null): void {
    this.token.set(jwt);
    if (jwt) {
      sessionStorage.setItem('fn_jwt', jwt);
    } else {
      sessionStorage.removeItem('fn_jwt');
      this.profile.set(null);
      this.unreadCount.set(0);
      this.isPlatformAdmin.set(false);
    }
  }

  isAuthenticated(): boolean {
    return !!this.token();
  }

  async loadPublicConfig(): Promise<void> {
    try {
      const res = await fetch('/api/config', { credentials: 'same-origin' });
      if (res.ok) {
        this.publicConfig.set(await res.json());
      }
    } catch {
      // ignora fallos de red iniciales
    }
  }

  async tryRefreshSession(): Promise<boolean> {
    if (this.refreshingPromise) {
      return this.refreshingPromise;
    }
    this.refreshingPromise = (async () => {
      try {
        let res = await fetch('/api/auth/refresh', { method: 'POST', credentials: 'same-origin' });
        if (res.status === 401) {
          await new Promise(r => setTimeout(r, 400));
          res = await fetch('/api/auth/refresh', { method: 'POST', credentials: 'same-origin' });
        }
        if (!res.ok) {
          this.setToken(null);
          return false;
        }
        const data = await res.json();
        if (data?.token) {
          this.setToken(data.token);
          return true;
        }
        return false;
      } catch {
        return false;
      } finally {
        this.refreshingPromise = null;
      }
    })();
    return this.refreshingPromise;
  }

  async refreshProfileAndUnread(): Promise<void> {
    const jwt = this.token();
    if (!jwt) return;
    try {
      const [meRes, unreadRes, adminRes] = await Promise.all([
        fetch('/api/me', { headers: { Authorization: `Bearer ${jwt}` }, credentials: 'same-origin' }),
        fetch('/api/notifications/unread-count', { headers: { Authorization: `Bearer ${jwt}` }, credentials: 'same-origin' }),
        fetch('/api/ads/admin/status', { headers: { Authorization: `Bearer ${jwt}` }, credentials: 'same-origin' }).catch(() => null)
      ]);
      if (meRes.ok) this.profile.set(await meRes.json());
      if (unreadRes.ok) {
        const body = await unreadRes.json();
        this.unreadCount.set(body.count ?? 0);
      }
      if (adminRes && adminRes.ok) {
        const body = await adminRes.json();
        this.isPlatformAdmin.set(!!body.isAdmin);
      } else {
        this.isPlatformAdmin.set(false);
      }
    } catch {
      // silencioso en polling
    }
  }

  async logout(): Promise<void> {
    try {
      await fetch('/api/auth/logout', { method: 'POST', credentials: 'same-origin' });
    } finally {
      this.setToken(null);
      await this.router.navigateByUrl('/login');
    }
  }
}
