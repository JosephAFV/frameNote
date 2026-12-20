import { CommonModule } from '@angular/common';
import { Component, OnInit, signal } from '@angular/core';
import { Router } from '@angular/router';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { NotificationItem } from '../core/models';

@Component({
  selector: 'fn-notifications-page',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="page-header">
      <div>
        <div class="eyebrow">Go 1.23 · MongoDB Atlas</div>
        <h1>Centro de Notificaciones</h1>
        <p>Avisos en tiempo real de nuevas versiones de video, observaciones y cambios de proyecto.</p>
      </div>
      @if (items().length > 0) {
        <button class="btn sm" type="button" (click)="markAll()">Marcar todas como leídas</button>
      }
    </div>

    @if (items().length === 0) {
      <div class="card"><p class="muted">No tienes notificaciones pendientes.</p></div>
    } @else {
      <div class="card">
        @for (n of items(); track n.id) {
          <div style="display: flex; justify-content: space-between; align-items: center; padding: 11px 0; border-bottom: 1px solid var(--border); cursor: pointer;"
               (click)="openNotification(n)">
            <div>
              @if (!n.read) { <span class="badge primary" style="margin-right: 8px;">Nueva</span> }
              <span [style.font-weight]="n.read ? '400' : '600'">{{ n.message }}</span>
            </div>
            <span class="muted" style="font-size: 12px;">{{ n.createdAt | date:'short' }}</span>
          </div>
        }
      </div>
    }
  `
})
export class NotificationsPageComponent implements OnInit {
  readonly items = signal<NotificationItem[]>([]);

  constructor(
    private readonly api: ApiService,
    private readonly auth: AuthService,
    private readonly router: Router
  ) {}

  async ngOnInit(): Promise<void> {
    this.items.set(await this.api.getNotifications());
  }

  async openNotification(n: NotificationItem): Promise<void> {
    if (!n.read) {
      await this.api.markNotificationRead(n.id).catch(() => {});
      await this.auth.refreshProfileAndUnread();
    }
    if (n.link) {
      await this.router.navigateByUrl(n.link);
    } else {
      this.items.set(await this.api.getNotifications());
    }
  }

  async markAll(): Promise<void> {
    await this.api.markAllNotificationsRead();
    this.items.set(await this.api.getNotifications());
    await this.auth.refreshProfileAndUnread();
  }
}
