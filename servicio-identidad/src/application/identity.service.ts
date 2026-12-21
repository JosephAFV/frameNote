import { Injectable, HttpStatus } from '@nestjs/common';
import { createHash, randomBytes, randomUUID } from 'crypto';
import * as bcrypt from 'bcryptjs';
import { OAuth2Client } from 'google-auth-library';
import { DbService } from '../infrastructure/db.service';
import { InternalClientsService } from '../infrastructure/clients.service';
import { ApiRuleError, normalizeEmail, validName, validPassword } from '../domain/rules';

export interface SessionResult {
  accountId: string;
  email: string;
  name: string;
  refreshToken: string;
  refreshExpiresAt: Date;
}

const REFRESH_TTL_MS = 30 * 24 * 3600 * 1000;
const RESET_TTL_MS = 60 * 60 * 1000;
const ROTATION_GRACE_MS = 20 * 1000;

@Injectable()
export class IdentityService {
  readonly googleClientId = (process.env.GOOGLE_CLIENT_ID || '').trim();
  private readonly googleClient = this.googleClientId ? new OAuth2Client(this.googleClientId) : null;
  private readonly dummyHash = bcrypt.hashSync(randomBytes(24).toString('hex'), 10);

  constructor(
    private readonly db: DbService,
    private readonly clients: InternalClientsService,
  ) {}

  private hashToken(raw: string): string {
    return createHash('sha256').update(raw).digest('hex');
  }

  private generateToken(): string {
    return randomBytes(32).toString('base64url');
  }

  private async openSession(account: any): Promise<SessionResult> {
    const raw = this.generateToken();
    const expiresAt = new Date(Date.now() + REFRESH_TTL_MS);
    await this.db.pool.query(
      `INSERT INTO refreshtoken_records (id, account_id, token_hash, expires_at, created_at)
       VALUES ($1, $2, $3, $4, $5)`,
      [randomUUID(), account.id, this.hashToken(raw), expiresAt, new Date()],
    );
    return {
      accountId: account.id,
      email: account.email,
      name: account.name,
      refreshToken: raw,
      refreshExpiresAt: expiresAt,
    };
  }

  async register(rawEmail: string, password: string, name: string): Promise<SessionResult> {
    const email = normalizeEmail(rawEmail);
    const cleanName = validName(name, 'Nombre');
    validPassword(password);
    const existing = await this.db.pool.query('SELECT id FROM account_records WHERE email = $1', [email]);
    if (existing.rows.length) throw new ApiRuleError('Correo ya registrado', HttpStatus.BAD_REQUEST);

    const id = randomUUID();
    const hash = await bcrypt.hash(password, 10);
    const now = new Date();
    await this.db.pool.query(
      `INSERT INTO account_records (id, email, password_hash, name, email_verified, created_at)
       VALUES ($1, $2, $3, $4, false, $5)`,
      [id, email, hash, cleanName, now],
    );
    try {
      await this.clients.createPersonalWorkspace(id, cleanName);
    } catch (err) {
      await this.db.pool.query('DELETE FROM account_records WHERE id = $1', [id]);
      throw err;
    }
    return this.openSession({ id, email, name: cleanName });
  }

  async login(rawEmail: string, password: string): Promise<SessionResult> {
    let email: string;
    try {
      email = normalizeEmail(rawEmail);
    } catch {
      throw new ApiRuleError('Credenciales incorrectas', HttpStatus.UNAUTHORIZED);
    }
    const { rows } = await this.db.pool.query('SELECT * FROM account_records WHERE email = $1', [email]);
    if (!rows.length) {
      await bcrypt.compare(password || '', this.dummyHash);
      throw new ApiRuleError('Credenciales incorrectas', HttpStatus.UNAUTHORIZED);
    }
    const account = rows[0];
    if (!account.password_hash) {
      throw new ApiRuleError(
        'Esta cuenta usa Google. Entra con Google o define una contraseña con «Olvidé mi contraseña».',
        HttpStatus.UNAUTHORIZED,
      );
    }
    const ok = await bcrypt.compare(password || '', account.password_hash);
    if (!ok) throw new ApiRuleError('Credenciales incorrectas', HttpStatus.UNAUTHORIZED);
    return this.openSession(account);
  }

  async loginWithGoogle(credential: string): Promise<SessionResult> {
    if (!this.googleClient || !this.googleClientId) {
      throw new ApiRuleError('El acceso con Google no está configurado', HttpStatus.BAD_REQUEST);
    }
    let payload: any;
    try {
      const ticket = await this.googleClient.verifyIdToken({
        idToken: credential,
        audience: this.googleClientId,
      });
      payload = ticket.getPayload();
    } catch {
      throw new ApiRuleError('Token de Google inválido', HttpStatus.UNAUTHORIZED);
    }
    if (!payload?.sub || !payload?.email || !payload?.email_verified) {
      throw new ApiRuleError('Google no verificó este correo', HttpStatus.UNAUTHORIZED);
    }
    const email = normalizeEmail(payload.email);
    const subject = String(payload.sub);
    let account: any = null;

    const bySub = await this.db.pool.query('SELECT * FROM account_records WHERE google_subject = $1', [subject]);
    if (bySub.rows.length) {
      account = bySub.rows[0];
    } else {
      const byEmail = await this.db.pool.query('SELECT * FROM account_records WHERE email = $1', [email]);
      if (byEmail.rows.length) account = byEmail.rows[0];
    }

    if (!account) {
      const id = randomUUID();
      const name = payload.name && String(payload.name).trim() ? String(payload.name).trim() : email.split('@')[0];
      await this.db.pool.query(
        `INSERT INTO account_records (id, email, name, google_subject, email_verified, created_at)
         VALUES ($1, $2, $3, $4, true, $5)`,
        [id, email, name, subject, new Date()],
      );
      try {
        await this.clients.createPersonalWorkspace(id, name);
      } catch (err) {
        await this.db.pool.query('DELETE FROM account_records WHERE id = $1', [id]);
        throw err;
      }
      account = { id, email, name };
    } else {
      if (account.google_subject && account.google_subject !== subject) {
        throw new ApiRuleError('El correo está vinculado a otra cuenta de Google', HttpStatus.UNAUTHORIZED);
      }
      await this.db.pool.query('UPDATE account_records SET google_subject = $1, email_verified = true WHERE id = $2', [
        subject,
        account.id,
      ]);
    }
    return this.openSession(account);
  }

  async refresh(rawToken: string | null): Promise<SessionResult> {
    if (!rawToken || !rawToken.trim()) throw new ApiRuleError('Sesión no iniciada', HttpStatus.UNAUTHORIZED);
    const hash = this.hashToken(rawToken);
    const { rows } = await this.db.pool.query('SELECT * FROM refreshtoken_records WHERE token_hash = $1', [hash]);
    if (!rows.length) throw new ApiRuleError('Sesión no válida', HttpStatus.UNAUTHORIZED);
    const current = rows[0];
    const now = Date.now();
    if (current.revoked_at) {
      const revokedMs = new Date(current.revoked_at).getTime();
      const recent = current.replaced_by && revokedMs + ROTATION_GRACE_MS > now;
      if (!recent && current.replaced_by) await this.revokeAll(current.account_id);
      throw new ApiRuleError('Sesión no válida', HttpStatus.UNAUTHORIZED);
    }
    if (new Date(current.expires_at).getTime() <= now) {
      throw new ApiRuleError('La sesión expiró', HttpStatus.UNAUTHORIZED);
    }
    const acc = await this.db.pool.query('SELECT * FROM account_records WHERE id = $1', [current.account_id]);
    if (!acc.rows.length) throw new ApiRuleError('Sesión no válida', HttpStatus.UNAUTHORIZED);

    const session = await this.openSession(acc.rows[0]);
    await this.db.pool.query('UPDATE refreshtoken_records SET revoked_at = $1, replaced_by = $2 WHERE id = $3', [
      new Date(),
      this.hashToken(session.refreshToken),
      current.id,
    ]);
    return session;
  }

  async logout(rawToken: string | null): Promise<void> {
    if (!rawToken || !rawToken.trim()) return;
    await this.db.pool.query('UPDATE refreshtoken_records SET revoked_at = $1 WHERE token_hash = $2 AND revoked_at IS NULL', [
      new Date(),
      this.hashToken(rawToken),
    ]);
  }

  async revokeAll(accountId: string): Promise<void> {
    await this.db.pool.query('UPDATE refreshtoken_records SET revoked_at = $1 WHERE account_id = $2 AND revoked_at IS NULL', [
      new Date(),
      accountId,
    ]);
  }

  async restartSessions(accountId: string): Promise<SessionResult> {
    await this.revokeAll(accountId);
    const { rows } = await this.db.pool.query('SELECT * FROM account_records WHERE id = $1', [accountId]);
    if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    return this.openSession(rows[0]);
  }

  async requestPasswordReset(rawEmail: string): Promise<void> {
    let email: string;
    try {
      email = normalizeEmail(rawEmail);
    } catch {
      return;
    }
    const { rows } = await this.db.pool.query('SELECT * FROM account_records WHERE email = $1', [email]);
    if (!rows.length) return;
    const acc = rows[0];
    const now = new Date();
    await this.db.pool.query(
      `UPDATE onetimetoken_records SET used_at = $1 WHERE account_id = $2 AND purpose = 'PASSWORD_RESET' AND used_at IS NULL`,
      [now, acc.id],
    );
    const raw = this.generateToken();
    const expiresAt = new Date(Date.now() + RESET_TTL_MS);
    await this.db.pool.query(
      `INSERT INTO onetimetoken_records (id, account_id, purpose, token_hash, expires_at, created_at)
       VALUES ($1, $2, 'PASSWORD_RESET', $3, $4, $5)`,
      [randomUUID(), acc.id, this.hashToken(raw), expiresAt, now],
    );
    const link = `${this.clients.appUrl}/#/reset?token=${raw}`;
    await this.clients.email(
      acc.email,
      'Restablece tu contraseña de FrameNote',
      `Hola ${acc.name},\n\nAbre este enlace para restablecer tu contraseña:\n\n${link}\n\nVence en 60 minutos.\n\n— FrameNote`,
    );
  }

  async resetPassword(rawToken: string, newPassword: string): Promise<void> {
    if (!rawToken || !rawToken.trim()) throw new ApiRuleError('Enlace inválido', HttpStatus.UNAUTHORIZED);
    const { rows } = await this.db.pool.query(
      `SELECT * FROM onetimetoken_records WHERE token_hash = $1 AND purpose = 'PASSWORD_RESET'`,
      [this.hashToken(rawToken)],
    );
    if (!rows.length || rows[0].used_at || new Date(rows[0].expires_at).getTime() <= Date.now()) {
      throw new ApiRuleError('Enlace inválido o vencido', HttpStatus.UNAUTHORIZED);
    }
    validPassword(newPassword);
    const hash = await bcrypt.hash(newPassword, 10);
    await this.db.pool.query('UPDATE account_records SET password_hash = $1, email_verified = true WHERE id = $2', [
      hash,
      rows[0].account_id,
    ]);
    await this.db.pool.query('UPDATE onetimetoken_records SET used_at = $1 WHERE id = $2', [new Date(), rows[0].id]);
    await this.revokeAll(rows[0].account_id);
  }

  // ==================== PROFILE & DIRECTORY ====================

  async profile(accountId: string) {
    const { rows } = await this.db.pool.query('SELECT * FROM account_records WHERE id = $1', [accountId]);
    if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    const a = rows[0];
    return {
      id: a.id,
      email: a.email,
      name: a.name,
      hasPassword: Boolean(a.password_hash),
      googleLinked: Boolean(a.google_subject),
      createdAt: a.created_at ? new Date(a.created_at).toISOString() : null,
    };
  }

  async rename(accountId: string, name: string) {
    const clean = validName(name, 'Nombre');
    const { rows } = await this.db.pool.query('UPDATE account_records SET name = $1 WHERE id = $2 RETURNING *', [clean, accountId]);
    if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    return this.profile(accountId);
  }

  async changePassword(accountId: string, currentPassword: string | undefined, newPassword: string): Promise<void> {
    const { rows } = await this.db.pool.query('SELECT * FROM account_records WHERE id = $1', [accountId]);
    if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    const a = rows[0];
    if (a.password_hash) {
      const ok = await bcrypt.compare(currentPassword || '', a.password_hash);
      if (!ok) throw new ApiRuleError('La contraseña actual es incorrecta', HttpStatus.UNAUTHORIZED);
    }
    validPassword(newPassword);
    const hash = await bcrypt.hash(newPassword, 10);
    await this.db.pool.query('UPDATE account_records SET password_hash = $1 WHERE id = $2', [hash, accountId]);
  }

  async lookupSummaries(ids: string[]) {
    const distinct = Array.from(new Set((ids || []).filter(Boolean)));
    if (!distinct.length) return [];
    const { rows } = await this.db.pool.query('SELECT id, name, email FROM account_records WHERE id = ANY($1)', [distinct]);
    return rows.map((r) => ({ id: r.id, name: r.name, email: r.email }));
  }

  async byEmail(rawEmail: string) {
    const email = normalizeEmail(rawEmail);
    const { rows } = await this.db.pool.query('SELECT id, name, email FROM account_records WHERE email = $1', [email]);
    if (!rows.length) throw new ApiRuleError('Cuenta no encontrada', HttpStatus.NOT_FOUND);
    return { id: rows[0].id, name: rows[0].name, email: rows[0].email };
  }
}
