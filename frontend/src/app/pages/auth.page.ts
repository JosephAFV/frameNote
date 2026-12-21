import { CommonModule } from '@angular/common';
import { AfterViewInit, Component, ElementRef, NgZone, OnDestroy, OnInit, ViewChild, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ToastService } from '../core/toast.service';

@Component({
  selector: 'fn-auth-page',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="auth-wrap" style="flex-direction: column;">
      <div class="auth-box">
        <div class="brand" style="padding: 0; margin-bottom: 18px;">
          <span class="brand-logo">▶</span>
          <span>FrameNote</span>
          <span class="brand-tag">Microservicios</span>
        </div>

        @if (mode() === 'login' || mode() === 'register') {
          <h2 style="margin: 0 0 6px;">{{ mode() === 'login' ? 'Iniciar sesión' : 'Crear cuenta' }}</h2>
          <p class="muted" style="margin: 0 0 20px;">
            Autenticación JWT centralizada en el API Gateway.
          </p>

          <div [style.display]="googleEnabled() ? 'block' : 'none'" style="margin-bottom: 16px;">
            <div #googleBtn style="display: flex; justify-content: center; min-height: 42px;"></div>
            <div style="display: flex; align-items: center; gap: 10px; margin-top: 16px;" class="muted">
              <span style="flex: 1; height: 1px; background: var(--border);"></span>
              <span style="font-size: 12px;">o con tu correo</span>
              <span style="flex: 1; height: 1px; background: var(--border);"></span>
            </div>
          </div>

          <form (ngSubmit)="submitAuth()">
            @if (mode() === 'register') {
              <div class="field">
                <label>Nombre completo</label>
                <input class="input" name="name" [(ngModel)]="name" required placeholder="Ej. Joseph Franco">
              </div>
            }
            <div class="field">
              <label>Correo electrónico</label>
              <input class="input" type="email" name="email" [(ngModel)]="email" required placeholder="nombre&#64;correo.com">
            </div>
            <div class="field">
              <label>Contraseña</label>
              <input class="input" type="password" name="password" [(ngModel)]="password" required minlength="8" placeholder="Mínimo 8 caracteres">
            </div>

            <button class="btn primary block" type="submit" [disabled]="busy()">
              {{ busy() ? 'Procesando...' : (mode() === 'login' ? 'Entrar a FrameNote' : 'Registrarme') }}
            </button>
          </form>

          <div style="margin-top: 16px; display: flex; justify-content: space-between; font-size: 13px;">
            @if (mode() === 'login') {
              <a routerLink="/register">Crear una cuenta</a>
              <a routerLink="/forgot">¿Olvidaste tu contraseña?</a>
            } @else {
              <a routerLink="/login">¿Ya tienes cuenta? Inicia sesión</a>
            }
          </div>
        }

        @if (mode() === 'forgot') {
          <h2 style="margin: 0 0 6px;">Recuperar contraseña</h2>
          <p class="muted" style="margin: 0 0 18px;">Enviaremos un enlace temporal mediante servicio-notificaciones (Go).</p>
          <form (ngSubmit)="submitForgot()">
            <div class="field">
              <label>Correo registrado</label>
              <input class="input" type="email" name="email" [(ngModel)]="email" required>
            </div>
            <button class="btn primary block" type="submit" [disabled]="busy()">Enviar enlace</button>
          </form>
          <div style="margin-top: 14px;"><a routerLink="/login">← Volver al inicio de sesión</a></div>
        }

        @if (mode() === 'reset') {
          <h2 style="margin: 0 0 6px;">Nueva contraseña</h2>
          <form (ngSubmit)="submitReset()">
            <div class="field">
              <label>Escribe tu nueva contraseña</label>
              <input class="input" type="password" name="password" [(ngModel)]="password" required minlength="8">
            </div>
            <button class="btn primary block" type="submit" [disabled]="busy()">Actualizar contraseña</button>
          </form>
        }
      </div>
      <div class="muted" style="margin-top: 14px; font-size: 12px; text-align: center;">
        <a href="/privacidad.html" target="_blank" rel="noopener noreferrer" style="color: inherit;">Privacidad</a>
        <span> · </span>
        <a href="/terminos.html" target="_blank" rel="noopener noreferrer" style="color: inherit;">Términos</a>
      </div>
    </div>
  `
})
export class AuthPageComponent implements OnInit, AfterViewInit, OnDestroy {
  @ViewChild('googleBtn') googleBtnRef?: ElementRef<HTMLDivElement>;

  readonly mode = signal<'login' | 'register' | 'forgot' | 'reset'>('login');
  readonly busy = signal(false);
  readonly googleEnabled = signal(false);

  name = '';
  email = '';
  password = '';
  resetToken = '';
  private gsiRetryTimer: any;

  constructor(
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly api: ApiService,
    private readonly auth: AuthService,
    private readonly toasts: ToastService,
    private readonly ngZone: NgZone
  ) {}

  ngOnInit(): void {
    const m = this.route.snapshot.data['mode'] || 'login';
    this.mode.set(m);
    this.resetToken = this.route.snapshot.queryParamMap.get('token') || '';
    const inv = this.route.snapshot.queryParamMap.get('invite');
    if (inv) sessionStorage.setItem('fn_pending_invite', inv);
  }

  async ngAfterViewInit(): Promise<void> {
    if (this.mode() !== 'login' && this.mode() !== 'register') return;
    if (!this.auth.publicConfig().googleClientId) {
      await this.auth.loadPublicConfig();
    }
    const clientId = this.auth.publicConfig().googleClientId;
    if (!clientId) return;
    this.googleEnabled.set(true);
    this.mountGoogleButton(clientId, 0);
  }

  ngOnDestroy(): void {
    if (this.gsiRetryTimer) clearTimeout(this.gsiRetryTimer);
  }

  private mountGoogleButton(clientId: string, attempt: number): void {
    const gsi = (window as any).google?.accounts?.id;
    const container = this.googleBtnRef?.nativeElement;
    if (!gsi || !container) {
      if (attempt < 25) {
        this.gsiRetryTimer = setTimeout(() => this.mountGoogleButton(clientId, attempt + 1), 200);
      }
      return;
    }
    container.innerHTML = '';
    gsi.initialize({
      client_id: clientId,
      callback: (response: { credential?: string }) => {
        if (response?.credential) {
          this.ngZone.run(() => this.handleGoogleCredential(response.credential!));
        }
      }
    });
    gsi.renderButton(container, {
      theme: 'filled_black',
      size: 'large',
      shape: 'rectangular',
      text: this.mode() === 'register' ? 'signup_with' : 'continue_with',
      width: 370,
      locale: 'es'
    });
  }

  private async handleGoogleCredential(credential: string): Promise<void> {
    this.busy.set(true);
    try {
      const invitation = sessionStorage.getItem('fn_pending_invite');
      const res = await this.api.loginWithGoogle({ credential, invitation });
      await this.completeSession(res);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo iniciar sesión con Google', 'error');
    } finally {
      this.busy.set(false);
    }
  }

  async submitAuth(): Promise<void> {
    this.busy.set(true);
    try {
      const invitation = sessionStorage.getItem('fn_pending_invite');
      const res = this.mode() === 'register'
        ? await this.api.register({ name: this.name.trim(), email: this.email.trim(), password: this.password, invitation })
        : await this.api.login({ email: this.email.trim(), password: this.password, invitation });

      await this.completeSession(res);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo iniciar sesión', 'error');
    } finally {
      this.busy.set(false);
    }
  }

  private async completeSession(res: any): Promise<void> {
    sessionStorage.removeItem('fn_pending_invite');
    this.auth.setToken(res.token);
    await this.auth.refreshProfileAndUnread();
    if (res.invitationError) {
      this.toasts.show(res.invitationError, 'error');
    }
    if (res.projectId) {
      this.toasts.show('Invitación aceptada.', 'success');
      await this.router.navigate(['/projects', res.projectId]);
    } else {
      await this.router.navigateByUrl('/');
    }
  }

  async submitForgot(): Promise<void> {
    this.busy.set(true);
    try {
      const res = await this.api.forgotPassword(this.email.trim());
      this.toasts.show(res.message, 'success');
      await this.router.navigateByUrl('/login');
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'Error al solicitar enlace', 'error');
    } finally {
      this.busy.set(false);
    }
  }

  async submitReset(): Promise<void> {
    this.busy.set(true);
    try {
      const res = await this.api.resetPassword(this.resetToken, this.password);
      this.toasts.show(res.message, 'success');
      await this.router.navigateByUrl('/login');
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'Enlace vencido o inválido', 'error');
    } finally {
      this.busy.set(false);
    }
  }
}
