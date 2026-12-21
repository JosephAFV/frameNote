import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth.service';
import { ToastService } from './core/toast.service';

@Component({
  selector: 'fn-root',
  standalone: true,
  imports: [CommonModule, RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    @if (auth.isAuthenticated()) {
      <div class="shell">
        <aside class="sidebar">
          <div class="brand">
            <span class="brand-logo">▶</span>
            <span>FrameNote</span>
            <span class="brand-tag">Angular</span>
          </div>

          <nav class="nav-group">
            <a class="nav-link" routerLink="/" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">
              <span>Proyectos</span>
            </a>
            <a class="nav-link" routerLink="/assistant" routerLinkActive="active">
              <span>Asistente IA</span>
              <span class="badge primary">GPT-4o</span>
            </a>
            <a class="nav-link" routerLink="/notifications" routerLinkActive="active">
              <span>Notificaciones</span>
              @if (auth.unreadCount() > 0) {
                <span class="badge danger">{{ auth.unreadCount() }}</span>
              }
            </a>
            @if (auth.isPlatformAdmin()) {
              <a class="nav-link" routerLink="/ads" routerLinkActive="active">
                <span>Admin · Ads</span>
                <span class="badge info">IMA</span>
              </a>
            }
            <a class="nav-link" routerLink="/billing" routerLinkActive="active">
              <span>Planes y Pagos</span>
            </a>
            <a class="nav-link" routerLink="/profile" routerLinkActive="active">
              <span>Mi Perfil</span>
            </a>
          </nav>

          <div style="margin-top: auto; padding-top: 14px; border-top: 1px solid var(--border);">
            @if (auth.profile(); as me) {
              <div style="padding: 6px 10px 10px;">
                <div style="font-weight: 600;">{{ me.name }}</div>
                <div class="muted" style="font-size: 12px; word-break: break-all;">{{ me.email }}</div>
              </div>
            }
            <button class="btn block sm" type="button" (click)="auth.logout()">Cerrar sesión</button>
            <div class="muted" style="margin-top: 10px; font-size: 12px; text-align: center;">
              <a href="/privacidad.html" target="_blank" rel="noopener noreferrer" style="color: inherit;">Privacidad</a>
              <span> · </span>
              <a href="/terminos.html" target="_blank" rel="noopener noreferrer" style="color: inherit;">Términos</a>
            </div>
          </div>
        </aside>

        <main class="main-area">
          <router-outlet></router-outlet>
        </main>
      </div>
    } @else {
      <router-outlet></router-outlet>
    }

    <div class="toast-stack">
      @for (t of toasts.items(); track t.id) {
        <div class="toast" [class.error]="t.kind === 'error'" [class.success]="t.kind === 'success'">
          {{ t.text }}
        </div>
      }
    </div>
  `
})
export class AppComponent implements OnInit, OnDestroy {
  private pollHandle: any;

  constructor(
    public readonly auth: AuthService,
    public readonly toasts: ToastService,
    private readonly router: Router
  ) {}

  async ngOnInit(): Promise<void> {
    await this.auth.loadPublicConfig();
    if (this.auth.isAuthenticated()) {
      await this.auth.refreshProfileAndUnread();
    }
    this.pollHandle = setInterval(() => {
      if (this.auth.isAuthenticated()) {
        this.auth.refreshProfileAndUnread();
      }
    }, 15000);
  }

  ngOnDestroy(): void {
    if (this.pollHandle) clearInterval(this.pollHandle);
  }
}
