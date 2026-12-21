import {
  Controller,
  Get,
  Post,
  Patch,
  Body,
  Headers,
  Req,
  Res,
  HttpException,
  HttpStatus,
} from '@nestjs/common';
import type { Request, Response } from 'express';
import { IdentityService, SessionResult } from '../application/identity.service';
import { InternalClientsService } from '../infrastructure/clients.service';
import { DbService } from '../infrastructure/db.service';
import { parseCookie } from '../domain/rules';

const COOKIE_NAME = 'fn_refresh';
const COOKIE_SECURE = (process.env.COOKIE_SECURE || 'false').toLowerCase() === 'true';

@Controller()
export class IdentityController {
  constructor(
    private readonly service: IdentityService,
    private readonly clients: InternalClientsService,
    private readonly db: DbService,
  ) {}

  private requireAccount(accountId?: string): string {
    if (!accountId || !accountId.trim()) {
      throw new HttpException({ error: 'No autenticado' }, HttpStatus.UNAUTHORIZED);
    }
    return accountId.trim();
  }

  private requireInternal(token?: string): void {
    if (!token || token !== this.clients.internalToken) {
      throw new HttpException({ error: 'Token interno inválido' }, HttpStatus.UNAUTHORIZED);
    }
  }

  private setRefreshCookie(res: Response, session: SessionResult) {
    const maxAge = Math.max(1, Math.floor((session.refreshExpiresAt.getTime() - Date.now()) / 1000));
    const parts = [
      `${COOKIE_NAME}=${encodeURIComponent(session.refreshToken)}`,
      'Path=/api/auth',
      `Max-Age=${maxAge}`,
      'HttpOnly',
      'SameSite=Strict',
    ];
    if (COOKIE_SECURE) parts.push('Secure');
    res.setHeader('Set-Cookie', parts.join('; '));
  }

  private clearRefreshCookie(res: Response) {
    const parts = [`${COOKIE_NAME}=`, 'Path=/api/auth', 'Max-Age=0', 'HttpOnly', 'SameSite=Strict'];
    if (COOKIE_SECURE) parts.push('Secure');
    res.setHeader('Set-Cookie', parts.join('; '));
  }

  private async respondSession(res: Response, session: SessionResult, invitation?: string) {
    this.setRefreshCookie(res, session);
    const body: Record<string, any> = {
      accountId: session.accountId,
      email: session.email,
      name: session.name,
    };
    if (invitation && invitation.trim()) {
      try {
        body.projectId = await this.clients.acceptInvitation(invitation.trim(), session.accountId);
      } catch (err: any) {
        body.invitationError = err?.response?.error || err?.message || 'No se pudo aceptar la invitación';
      }
    }
    return res.status(200).json(body);
  }

  @Get('/actuator/health')
  async health() {
    await this.db.pool.query('SELECT 1');
    return { status: 'UP', service: 'servicio-identidad', runtime: 'NestJS (TypeScript)' };
  }

  @Get('/v3/api-docs')
  openApi() {
    return {
      openapi: '3.0.3',
      info: {
        title: 'FrameNote · Servicio de Identidad (NestJS)',
        version: '2.0.0',
        description: 'Cuentas, contraseñas BCrypt, Google OAuth y refresh tokens rotativos en PostgreSQL (sin JWT; JWT vive en el API Gateway).',
      },
      paths: {
        '/api/config': { get: { summary: 'Configuración pública de OAuth y pagos' } },
        '/api/auth/register': { post: { summary: 'Registrar cuenta' } },
        '/api/auth/login': { post: { summary: 'Iniciar sesión con correo y contraseña' } },
        '/api/auth/google': { post: { summary: 'Iniciar sesión con Google OAuth' } },
        '/api/auth/refresh': { post: { summary: 'Rotar refresh token' } },
        '/api/auth/logout': { post: { summary: 'Cerrar sesión' } },
        '/api/me': { get: { summary: 'Perfil actual' }, patch: { summary: 'Actualizar nombre' } },
      },
    };
  }

  @Get('/api/config')
  config() {
    return {
      googleClientId: this.service.googleClientId,
      paymentsProvider: process.env.PAYMENTS_PROVIDER || 'simulated',
      paypalMode: process.env.PAYPAL_MODE || 'sandbox',
    };
  }

  @Post('/api/auth/register')
  async register(@Body() body: { email: string; name: string; password: string; invitation?: string }, @Res() res: Response) {
    const session = await this.service.register(body?.email, body?.password, body?.name);
    return this.respondSession(res, session, body?.invitation);
  }

  @Post('/api/auth/login')
  async login(@Body() body: { email: string; password: string; invitation?: string }, @Res() res: Response) {
    const session = await this.service.login(body?.email, body?.password);
    return this.respondSession(res, session, body?.invitation);
  }

  @Post('/api/auth/google')
  async google(@Body() body: { credential: string; invitation?: string }, @Res() res: Response) {
    const session = await this.service.loginWithGoogle(body?.credential);
    return this.respondSession(res, session, body?.invitation);
  }

  @Post('/api/auth/refresh')
  async refresh(@Req() req: Request, @Res() res: Response) {
    const token = parseCookie(req.headers.cookie, COOKIE_NAME);
    const session = await this.service.refresh(token);
    return this.respondSession(res, session);
  }

  @Post('/api/auth/logout')
  async logout(@Req() req: Request, @Res() res: Response) {
    const token = parseCookie(req.headers.cookie, COOKIE_NAME);
    await this.service.logout(token);
    this.clearRefreshCookie(res);
    return res.status(200).json({ loggedOut: true });
  }

  @Post('/api/auth/password/forgot')
  async forgot(@Body() body: { email: string }) {
    await this.service.requestPasswordReset(body?.email);
    return { message: 'Si el correo está registrado, recibirás un enlace para restablecer la contraseña.' };
  }

  @Post('/api/auth/password/reset')
  async reset(@Body() body: { token: string; password: string }) {
    await this.service.resetPassword(body?.token, body?.password);
    return { message: 'Contraseña actualizada. Ya puedes iniciar sesión.' };
  }

  @Get('/api/me')
  me(@Headers('x-account-id') accountId?: string) {
    return this.service.profile(this.requireAccount(accountId));
  }

  @Patch('/api/me')
  rename(@Body() body: { name: string }, @Headers('x-account-id') accountId?: string) {
    return this.service.rename(this.requireAccount(accountId), body?.name);
  }

  @Post('/api/me/password')
  async changePassword(
    @Body() body: { currentPassword?: string; newPassword: string },
    @Headers('x-account-id') accountId: string | undefined,
    @Res() res: Response,
  ) {
    const id = this.requireAccount(accountId);
    await this.service.changePassword(id, body?.currentPassword, body?.newPassword);
    const session = await this.service.restartSessions(id);
    return this.respondSession(res, session);
  }

  @Post('/internal/accounts/lookup')
  internalLookup(@Body() body: { ids?: string[] }, @Headers('x-internal-token') token?: string) {
    this.requireInternal(token);
    return this.service.lookupSummaries(body?.ids || []);
  }

  @Post('/internal/accounts/by-email')
  internalByEmail(@Body() body: { email: string }, @Headers('x-internal-token') token?: string) {
    this.requireInternal(token);
    return this.service.byEmail(body?.email);
  }
}
