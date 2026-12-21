import { Injectable, HttpException, HttpStatus } from '@nestjs/common';

@Injectable()
export class InternalClientsService {
  readonly internalToken = process.env.INTERNAL_TOKEN || 'dev-only-internal-token-0123456789';
  readonly appUrl = (process.env.APP_URL || 'http://localhost:3000').replace(/\/+$/, '');
  private readonly espaciosUrl = (process.env.ESPACIOS_URL || 'http://servicio-espacios:8082').replace(/\/+$/, '');
  private readonly notificacionesUrl = (process.env.NOTIFICACIONES_URL || 'http://servicio-notificaciones:8086').replace(/\/+$/, '');

  async createPersonalWorkspace(ownerId: string, ownerName: string): Promise<void> {
    const res = await fetch(`${this.espaciosUrl}/internal/workspaces`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Internal-Token': this.internalToken },
      body: JSON.stringify({ ownerId, ownerName }),
    });
    if (!res.ok) {
      throw new HttpException({ error: 'No se pudo provisionar el espacio personal' }, HttpStatus.BAD_GATEWAY);
    }
  }

  async acceptInvitation(token: string, accountId: string): Promise<string> {
    const res = await fetch(`${this.espaciosUrl}/internal/invitations/accept`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Internal-Token': this.internalToken },
      body: JSON.stringify({ token, accountId }),
    });
    const text = await res.text();
    let parsed: any = null;
    try {
      parsed = text ? JSON.parse(text) : null;
    } catch {
      parsed = null;
    }
    if (!res.ok) {
      throw new HttpException({ error: parsed?.error || 'Invitación inválida' }, res.status as HttpStatus);
    }
    return parsed?.projectId;
  }

  async email(to: string, subject: string, body: string): Promise<void> {
    try {
      await fetch(`${this.notificacionesUrl}/internal/emails`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Internal-Token': this.internalToken },
        body: JSON.stringify({ to, subject, body }),
      });
    } catch {
      // Best-effort email
    }
  }
}
