import { CommonModule } from '@angular/common';
import { Component, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Profile } from '../core/models';
import { ToastService } from '../core/toast.service';

@Component({
  selector: 'fn-profile-page',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-header">
      <div>
        <div class="eyebrow">Cuenta</div>
        <h1>Mi Perfil y Seguridad</h1>
      </div>
    </div>

    @if (profile(); as me) {
      <div class="grid-2">
        <div class="card">
          <h3 style="margin-top: 0;">Datos personales</h3>
          <form (ngSubmit)="saveName()">
            <div class="field"><label>Correo</label><input class="input" [value]="me.email" disabled></div>
            <div class="field"><label>Nombre visible</label><input class="input" name="n" [(ngModel)]="name" required></div>
            <button class="btn primary" type="submit">Actualizar nombre</button>
          </form>
        </div>

        <div class="card">
          <h3 style="margin-top: 0;">Cambiar contraseña</h3>
          <form (ngSubmit)="savePassword()">
            @if (me.hasPassword) {
              <div class="field"><label>Contraseña actual</label><input class="input" type="password" name="cp" [(ngModel)]="currentPassword" required></div>
            }
            <div class="field"><label>Nueva contraseña</label><input class="input" type="password" name="np" [(ngModel)]="newPassword" required minlength="8"></div>
            <button class="btn primary" type="submit">Actualizar contraseña y rotar JWT</button>
          </form>
        </div>
      </div>
    }
  `
})
export class ProfilePageComponent implements OnInit {
  readonly profile = signal<Profile | null>(null);
  name = '';
  currentPassword = '';
  newPassword = '';

  constructor(
    private readonly api: ApiService,
    private readonly auth: AuthService,
    private readonly toasts: ToastService
  ) {}

  async ngOnInit(): Promise<void> {
    const me = await this.api.getMe();
    this.profile.set(me);
    this.name = me.name;
  }

  async saveName(): Promise<void> {
    try {
      const updated = await this.api.renameMe(this.name.trim());
      this.profile.set(updated);
      await this.auth.refreshProfileAndUnread();
      this.toasts.show('Nombre actualizado.', 'success');
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo actualizar', 'error');
    }
  }

  async savePassword(): Promise<void> {
    try {
      const res = await this.api.changePassword(this.currentPassword, this.newPassword);
      if (res?.token) this.auth.setToken(res.token);
      this.currentPassword = '';
      this.newPassword = '';
      this.toasts.show('Contraseña actualizada y sesión renovada por el API Gateway.', 'success');
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo cambiar la contraseña', 'error');
    }
  }
}
