import { Injectable, HttpStatus } from '@nestjs/common';
import { createHash, randomBytes, randomUUID } from 'crypto';
import { DbService } from '../infrastructure/db.service';
import { InternalClientsService } from '../infrastructure/clients.service';
import {
  ApiRuleError,
  BILLING_PERIOD_DAYS,
  MAX_DESCRIPTION_LENGTH,
  PLANS,
  PlanSpec,
  PROJECT_STATE_LABELS,
  isEditable,
  isOverdue,
  normalizeEmail,
  planOf,
  requireEditable,
  todayIsoDate,
  validApproval,
  validFileSize,
  validName,
  validProjectTransition,
  validQuota,
} from '../domain/rules';

@Injectable()
export class EspaciosService {
  constructor(
    private readonly db: DbService,
    private readonly clients: InternalClientsService,
  ) {}

  private iso(val: any): string | null {
    if (!val) return null;
    if (val instanceof Date) return val.toISOString();
    return new Date(val).toISOString();
  }

  private isoDate(val: any): string | null {
    if (!val) return null;
    if (val instanceof Date) return val.toISOString().slice(0, 10);
    return String(val).slice(0, 10);
  }

  private mapProject(row: any) {
    return {
      id: row.id,
      workspaceId: row.workspace_id,
      name: row.name,
      client: row.client ?? null,
      description: row.description ?? null,
      dueDate: this.isoDate(row.due_date),
      status: row.status,
      createdAt: this.iso(row.created_at),
    };
  }

  private usageOf(ws: any) {
    const plan = planOf(ws.plan);
    return {
      plan: plan.id,
      planName: plan.displayName,
      planExpiresAt: this.iso(ws.plan_expires_at),
      usedBytes: Number(ws.used_bytes || 0),
      maxBytes: Number(ws.max_bytes || plan.maxStorageBytes),
      maxProjects: Number(ws.max_projects || plan.maxActiveProjects),
      maxFileBytes: plan.maxFileBytes,
    };
  }

  private async getWorkspace(workspaceId: string, userId: string) {
    const { rows } = await this.db.pool.query('SELECT * FROM workspace_records WHERE id = $1', [workspaceId]);
    if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    const mem = await this.db.pool.query(
      'SELECT role FROM membership_records WHERE workspace_id = $1 AND account_id = $2',
      [workspaceId, userId],
    );
    if (!mem.rows.length) throw new ApiRuleError('No perteneces a este espacio', HttpStatus.FORBIDDEN);
    return rows[0];
  }

  private async requireOwner(workspaceId: string, userId: string) {
    const ws = await this.getWorkspace(workspaceId, userId);
    if (ws.owner_id !== userId) throw new ApiRuleError('Solo el propietario puede hacerlo', HttpStatus.FORBIDDEN);
    return ws;
  }

  private async getProjectWithRole(projectId: string, userId: string): Promise<{ project: any; role: string }> {
    const { rows } = await this.db.pool.query('SELECT * FROM project_records WHERE id = $1', [projectId]);
    if (!rows.length || rows[0].status === 'DELETED') {
      throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    }
    const project = rows[0];
    await this.getWorkspace(project.workspace_id, userId);
    const pm = await this.db.pool.query(
      'SELECT role FROM projectmember_records WHERE project_id = $1 AND account_id = $2',
      [projectId, userId],
    );
    if (!pm.rows.length) throw new ApiRuleError('Sin acceso al proyecto', HttpStatus.FORBIDDEN);
    return { project, role: pm.rows[0].role };
  }

  private async ensureWorkspaceMembership(workspaceId: string, accountId: string) {
    const { rows } = await this.db.pool.query(
      'SELECT id FROM membership_records WHERE workspace_id = $1 AND account_id = $2',
      [workspaceId, accountId],
    );
    if (!rows.length) {
      await this.db.pool.query(
        'INSERT INTO membership_records (id, workspace_id, account_id, role, created_at) VALUES ($1, $2, $3, $4, $5)',
        [randomUUID(), workspaceId, accountId, 'MEMBER', new Date()],
      );
    }
  }

  async recordAudit(projectId: string, actorId: string, action: string): Promise<void> {
    await this.db.pool.query(
      'INSERT INTO auditlog_records (id, actor_id, project_id, action, created_at) VALUES ($1, $2, $3, $4, $5)',
      [randomUUID(), actorId, projectId, action, new Date()],
    );
  }

  // ==================== WORKSPACES ====================

  async accessibleWorkspaces(userId: string) {
    const { rows } = await this.db.pool.query(
      `SELECT w.id, w.name, m.role
       FROM membership_records m
       JOIN workspace_records w ON w.id = m.workspace_id
       WHERE m.account_id = $1`,
      [userId],
    );
    return rows.map((r) => ({ id: r.id, name: r.name, role: r.role }));
  }

  async usage(workspaceId: string, userId: string) {
    const ws = await this.getWorkspace(workspaceId, userId);
    return this.usageOf(ws);
  }

  async createPersonalWorkspace(ownerId: string, ownerName: string) {
    if (!ownerId || !ownerId.trim()) throw new ApiRuleError('Cuenta requerida', HttpStatus.BAD_REQUEST);
    const existing = await this.db.pool.query('SELECT id, name FROM workspace_records WHERE owner_id = $1 LIMIT 1', [ownerId]);
    if (existing.rows.length) {
      return { id: existing.rows[0].id, name: existing.rows[0].name, role: 'OWNER' };
    }
    const cleanName = `Espacio de ${validName(ownerName, 'Nombre')}`;
    const wsId = randomUUID();
    const free = PLANS.FREE;
    const now = new Date();
    await this.db.pool.query(
      `INSERT INTO workspace_records
        (id, owner_id, name, plan, max_bytes, used_bytes, reserved_bytes, max_projects, plan_expires_at, created_at)
       VALUES ($1, $2, $3, $4, $5, 0, 0, $6, NULL, $7)`,
      [wsId, ownerId, cleanName, free.id, free.maxStorageBytes, free.maxActiveProjects, now],
    );
    await this.db.pool.query(
      'INSERT INTO membership_records (id, workspace_id, account_id, role, created_at) VALUES ($1, $2, $3, $4, $5)',
      [randomUUID(), wsId, ownerId, 'OWNER', now],
    );
    return { id: wsId, name: cleanName, role: 'OWNER' };
  }

  async ownerWorkspace(workspaceId: string, userId: string) {
    const ws = await this.requireOwner(workspaceId, userId);
    return { id: ws.id, name: ws.name, ownerId: ws.owner_id, usage: this.usageOf(ws) };
  }

  async effectivePlan(accountId: string, workspaceId?: string, projectId?: string) {
    let best: PlanSpec = PLANS.FREE;
    if (projectId && projectId.trim()) {
      const { project } = await this.getProjectWithRole(projectId, accountId);
      const { rows } = await this.db.pool.query('SELECT plan FROM workspace_records WHERE id = $1', [project.workspace_id]);
      best = rows.length ? planOf(rows[0].plan) : PLANS.FREE;
    } else if (workspaceId && workspaceId.trim()) {
      const ws = await this.getWorkspace(workspaceId, accountId);
      best = planOf(ws.plan);
    } else {
      const { rows } = await this.db.pool.query(
        `SELECT w.plan FROM membership_records m
         JOIN workspace_records w ON w.id = m.workspace_id
         WHERE m.account_id = $1`,
        [accountId],
      );
      for (const r of rows) {
        const candidate = planOf(r.plan);
        if (candidate.rank > best.rank) best = candidate;
      }
    }
    return { plan: best.id, adsFree: best.id !== 'FREE' };
  }

  // ==================== PROJECTS ====================

  private validateProjectDetails(
    name: string,
    client?: string | null,
    description?: string | null,
    dueDate?: string | null,
    previousDue?: string | null,
  ) {
    const cleanName = validName(name, 'Nombre del proyecto');
    const cleanClient = !client || !client.trim() ? null : validName(client, 'Cliente');
    if (description && description.trim().length > MAX_DESCRIPTION_LENGTH) {
      throw new ApiRuleError(`La descripción admite hasta ${MAX_DESCRIPTION_LENGTH} caracteres`, HttpStatus.BAD_REQUEST);
    }
    const cleanDesc = !description || !description.trim() ? null : description.trim();
    const cleanDue = !dueDate || !dueDate.trim() ? null : dueDate.trim().slice(0, 10);
    const today = todayIsoDate();
    if (cleanDue && cleanDue !== previousDue && cleanDue < today) {
      throw new ApiRuleError('La fecha de entrega no puede estar en el pasado', HttpStatus.BAD_REQUEST);
    }
    return { name: cleanName, client: cleanClient, description: cleanDesc, dueDate: cleanDue };
  }

  async createProject(workspaceId: string, userId: string, body: any) {
    const ws = await this.requireOwner(workspaceId, userId);
    const { rows: activeRows } = await this.db.pool.query(
      `SELECT COUNT(*)::int AS cnt FROM project_records WHERE workspace_id = $1 AND status NOT IN ('ARCHIVED', 'DELETED')`,
      [workspaceId],
    );
    const plan = planOf(ws.plan);
    if (activeRows[0].cnt >= Number(ws.max_projects)) {
      throw new ApiRuleError(
        `Alcanzaste el límite de ${ws.max_projects} proyecto(s) activo(s) del plan ${plan.displayName}. Mejora tu plan o archiva un proyecto.`,
        HttpStatus.BAD_REQUEST,
      );
    }
    const details = this.validateProjectDetails(body?.name, body?.client, body?.description, body?.dueDate, null);
    const id = randomUUID();
    const now = new Date();
    const { rows } = await this.db.pool.query(
      `INSERT INTO project_records (id, workspace_id, name, client, description, due_date, status, created_at)
       VALUES ($1, $2, $3, $4, $5, $6, 'DRAFT', $7) RETURNING *`,
      [id, workspaceId, details.name, details.client, details.description, details.dueDate, now],
    );
    await this.db.pool.query(
      `INSERT INTO projectmember_records (id, project_id, account_id, role, created_at) VALUES ($1, $2, $3, 'OWNER', $4)`,
      [randomUUID(), id, userId, now],
    );
    await this.recordAudit(id, userId, 'PROJECT_CREATED');
    return this.mapProject(rows[0]);
  }

  async updateProjectDetails(projectId: string, actorId: string, body: any) {
    const { project, role } = await this.getProjectWithRole(projectId, actorId);
    if (role !== 'OWNER') throw new ApiRuleError('Tu rol no permite esta acción', HttpStatus.FORBIDDEN);
    if (project.status === 'ARCHIVED') throw new ApiRuleError('Un proyecto archivado no se puede editar', HttpStatus.BAD_REQUEST);

    const prevDue = this.isoDate(project.due_date);
    const details = this.validateProjectDetails(body?.name, body?.client, body?.description, body?.dueDate, prevDue);
    const { rows } = await this.db.pool.query(
      `UPDATE project_records SET name = $1, client = $2, description = $3, due_date = $4 WHERE id = $5 RETURNING *`,
      [details.name, details.client, details.description, details.dueDate, projectId],
    );
    if (prevDue !== details.dueDate) {
      const when = details.dueDate ?? 'sin fecha';
      const { rows: mems } = await this.db.pool.query('SELECT account_id FROM projectmember_records WHERE project_id = $1', [projectId]);
      const others = mems.map((m) => m.account_id).filter((id) => id !== actorId);
      await this.clients.notify(others, `La entrega de «${details.name}» ahora es ${when}`, `/projects/${projectId}`);
      await this.recordAudit(projectId, actorId, `PROJECT_DUE:${when}`);
    } else {
      await this.recordAudit(projectId, actorId, 'PROJECT_UPDATED');
    }
    return this.mapProject(rows[0]);
  }

  async dashboard(userId: string) {
    const today = todayIsoDate();
    const { rows } = await this.db.pool.query(
      `SELECT p.*, pm.role AS member_role, w.name AS workspace_name
       FROM projectmember_records pm
       JOIN project_records p ON p.id = pm.project_id
       LEFT JOIN workspace_records w ON w.id = p.workspace_id
       WHERE pm.account_id = $1 AND p.status <> 'DELETED'`,
      [userId],
    );
    const cards = rows.map((r) => {
      const proj = this.mapProject(r);
      return {
        project: proj,
        role: r.member_role,
        workspaceName: r.workspace_name || 'Espacio',
        overdue: isOverdue(proj.dueDate, proj.status, today),
      };
    });
    cards.sort((a, b) => {
      const da = a.project.dueDate || '9999-12-31';
      const db = b.project.dueDate || '9999-12-31';
      if (da !== db) return da < db ? -1 : 1;
      return (b.project.createdAt || '').localeCompare(a.project.createdAt || '');
    });
    return cards;
  }

  async listProjects(workspaceId: string, userId: string) {
    await this.getWorkspace(workspaceId, userId);
    const { rows } = await this.db.pool.query(
      `SELECT p.* FROM project_records p
       JOIN projectmember_records pm ON pm.project_id = p.id
       WHERE p.workspace_id = $1 AND p.status <> 'DELETED' AND pm.account_id = $2
       ORDER BY p.created_at DESC`,
      [workspaceId, userId],
    );
    return rows.map((r) => this.mapProject(r));
  }

  async projectAccess(projectId: string, userId: string) {
    const { project, role } = await this.getProjectWithRole(projectId, userId);
    return { project: this.mapProject(project), role };
  }

  async projectContext(projectId: string, userId: string) {
    const { project, role } = await this.getProjectWithRole(projectId, userId);
    const { rows: mems } = await this.db.pool.query(
      'SELECT account_id, role FROM projectmember_records WHERE project_id = $1',
      [projectId],
    );
    return {
      projectId: project.id,
      workspaceId: project.workspace_id,
      name: project.name,
      status: project.status,
      editable: isEditable(project.status),
      role,
      members: mems.map((m) => ({ accountId: m.account_id, role: m.role })),
    };
  }

  async changeState(projectId: string, actorId: string, next: string) {
    const { project, role } = await this.getProjectWithRole(projectId, actorId);
    const hasVersion = next !== 'IN_REVIEW' || (await this.clients.hasAvailableVersion(projectId));
    validProjectTransition(project.status, next, role, hasVersion);
    if (next === 'APPROVED' && project.status === 'IN_REVIEW') {
      const unresolved = await this.clients.unresolvedReviews(projectId);
      validApproval(unresolved);
    }
    const previous = project.status;
    const { rows } = await this.db.pool.query(
      'UPDATE project_records SET status = $1 WHERE id = $2 RETURNING *',
      [next, projectId],
    );
    const actorName = await this.clients.accountName(actorId);
    const label = PROJECT_STATE_LABELS[next] || next;
    const { rows: mems } = await this.db.pool.query('SELECT account_id FROM projectmember_records WHERE project_id = $1', [projectId]);
    const others = mems.map((m) => m.account_id).filter((id) => id !== actorId);
    await this.clients.notify(others, `${actorName} cambió «${project.name}» a ${label}`, `/projects/${projectId}`);
    await this.recordAudit(projectId, actorId, `PROJECT_STATE:${previous}->${next}`);
    return this.mapProject(rows[0]);
  }

  async deleteProject(projectId: string, actorId: string) {
    const { project, role } = await this.getProjectWithRole(projectId, actorId);
    if (role !== 'OWNER') throw new ApiRuleError('Tu rol no permite esta acción', HttpStatus.FORBIDDEN);
    await this.clients.removeProjectVideos(projectId);
    await this.db.pool.query(`UPDATE project_records SET status = 'DELETED' WHERE id = $1`, [projectId]);
    await this.recordAudit(projectId, actorId, `PROJECT_DELETED:${project.id}`);
  }

  // ==================== MEMBERS & INVITATIONS ====================

  async members(projectId: string, userId: string) {
    const { role } = await this.getProjectWithRole(projectId, userId);
    const { rows: list } = await this.db.pool.query(
      'SELECT account_id, role FROM projectmember_records WHERE project_id = $1 ORDER BY created_at ASC',
      [projectId],
    );
    const people = await this.clients.lookupAccounts(list.map((m) => m.account_id));
    const members = list.map((m) => ({
      accountId: m.account_id,
      name: people[m.account_id]?.name || 'Cuenta eliminada',
      email: people[m.account_id]?.email || null,
      role: m.role,
    }));
    let invitations: any[] = [];
    if (role === 'OWNER') {
      const { rows: invs } = await this.db.pool.query(
        `SELECT id, email, role, expires_at FROM invitation_records
         WHERE project_id = $1 AND revoked = false AND accepted_at IS NULL AND expires_at > NOW()`,
        [projectId],
      );
      invitations = invs.map((i) => ({
        id: i.id,
        email: i.email,
        role: i.role,
        expiresAt: this.iso(i.expires_at),
      }));
    }
    return { members, invitations };
  }

  async inviteMember(projectId: string, actorId: string, rawEmail: string, role: string) {
    const { project, role: actorRole } = await this.getProjectWithRole(projectId, actorId);
    if (actorRole !== 'OWNER') throw new ApiRuleError('Tu rol no permite esta acción', HttpStatus.FORBIDDEN);
    requireEditable(project.status);
    if (role !== 'EDITOR' && role !== 'REVIEWER') {
      throw new ApiRuleError('Rol no permitido', HttpStatus.BAD_REQUEST);
    }
    const email = normalizeEmail(rawEmail);
    const inviterName = await this.clients.accountName(actorId);
    const existing = await this.clients.accountByEmail(email);
    const roleLabel = role === 'EDITOR' ? 'editor' : 'revisor';

    if (existing) {
      const dup = await this.db.pool.query(
        'SELECT id FROM projectmember_records WHERE project_id = $1 AND account_id = $2',
        [projectId, existing.id],
      );
      if (dup.rows.length) throw new ApiRuleError('Esa cuenta ya participa en el proyecto', HttpStatus.BAD_REQUEST);
      await this.ensureWorkspaceMembership(project.workspace_id, existing.id);
      await this.db.pool.query(
        'INSERT INTO projectmember_records (id, project_id, account_id, role, created_at) VALUES ($1, $2, $3, $4, $5)',
        [randomUUID(), projectId, existing.id, role, new Date()],
      );
      await this.clients.notify([existing.id], `${inviterName} te agregó al proyecto «${project.name}» como ${roleLabel}`, `/projects/${projectId}`);
      await this.clients.email(
        existing.email,
        `Te agregaron a «${project.name}» en FrameNote`,
        `Hola ${existing.name},\n\n${inviterName} te agregó al proyecto «${project.name}» como ${roleLabel}.\n\nÁbrelo aquí: ${this.clients.appUrl}/#/projects/${projectId}\n\n— FrameNote`,
      );
      await this.recordAudit(projectId, actorId, `MEMBER_ADDED:${existing.email}:${role}`);
      return { invited: false, message: 'Integrante agregado. Ya puede ver el proyecto.' };
    }

    await this.db.pool.query(
      `UPDATE invitation_records SET revoked = true WHERE project_id = $1 AND email = $2 AND revoked = false AND accepted_at IS NULL`,
      [projectId, email],
    );
    const rawToken = randomBytes(32).toString('base64url');
    const tokenHash = createHash('sha256').update(rawToken).digest('hex');
    const expiresAt = new Date(Date.now() + 7 * 24 * 3600 * 1000);
    await this.db.pool.query(
      `INSERT INTO invitation_records (id, project_id, token_hash, role, email, invited_by, expires_at, revoked, created_at)
       VALUES ($1, $2, $3, $4, $5, $6, $7, false, $8)`,
      [randomUUID(), projectId, tokenHash, role, email, actorId, expiresAt, new Date()],
    );
    const link = `${this.clients.appUrl}/#/?invite=${rawToken}`;
    await this.clients.email(
      email,
      `${inviterName} te invitó a revisar «${project.name}»`,
      `Hola,\n\n${inviterName} te invitó a colaborar en el proyecto «${project.name}» como ${roleLabel}.\n\nAcepta la invitación aquí:\n\n${link}\n\nEl enlace vence en 7 días.\n\n— FrameNote`,
    );
    await this.recordAudit(projectId, actorId, `INVITATION_SENT:${email}:${role}`);
    return { invited: true, message: `Enviamos una invitación a ${email}.` };
  }

  async acceptInvitation(rawToken: string, userId: string) {
    if (!rawToken || !rawToken.trim()) throw new ApiRuleError('Invitación inválida', HttpStatus.UNAUTHORIZED);
    const tokenHash = createHash('sha256').update(rawToken.trim()).digest('hex');
    const { rows } = await this.db.pool.query('SELECT * FROM invitation_records WHERE token_hash = $1', [tokenHash]);
    if (!rows.length) throw new ApiRuleError('Invitación inválida', HttpStatus.UNAUTHORIZED);
    const inv = rows[0];
    if (inv.revoked || inv.accepted_at || new Date(inv.expires_at).getTime() < Date.now()) {
      throw new ApiRuleError('La invitación venció o fue revocada', HttpStatus.UNAUTHORIZED);
    }
    const invited = await this.clients.accountByEmail(inv.email);
    if (invited?.id !== userId) {
      throw new ApiRuleError('Esta invitación es para otro correo. Entra con la cuenta invitada.', HttpStatus.FORBIDDEN);
    }
    const { rows: projs } = await this.db.pool.query('SELECT * FROM project_records WHERE id = $1', [inv.project_id]);
    if (!projs.length || projs[0].status === 'DELETED') {
      throw new ApiRuleError('El proyecto ya no existe', HttpStatus.NOT_FOUND);
    }
    const project = projs[0];
    const dup = await this.db.pool.query(
      'SELECT role FROM projectmember_records WHERE project_id = $1 AND account_id = $2',
      [project.id, userId],
    );
    if (!dup.rows.length) {
      await this.ensureWorkspaceMembership(project.workspace_id, userId);
      await this.db.pool.query(
        'INSERT INTO projectmember_records (id, project_id, account_id, role, created_at) VALUES ($1, $2, $3, $4, $5)',
        [randomUUID(), project.id, userId, inv.role, new Date()],
      );
    }
    await this.db.pool.query('UPDATE invitation_records SET accepted_at = $1 WHERE id = $2', [new Date(), inv.id]);
    const name = await this.clients.accountName(userId);
    if (inv.invited_by) {
      await this.clients.notify([inv.invited_by], `${name} aceptó la invitación a «${project.name}»`, `/projects/${project.id}`);
    }
    await this.recordAudit(project.id, userId, `INVITATION_ACCEPTED:${inv.email}`);
    return this.projectAccess(project.id, userId);
  }

  async revokeMember(projectId: string, actorId: string, accountId: string) {
    const { project, role } = await this.getProjectWithRole(projectId, actorId);
    if (role !== 'OWNER') throw new ApiRuleError('Tu rol no permite esta acción', HttpStatus.FORBIDDEN);
    const { rows } = await this.db.pool.query(
      'SELECT id, role FROM projectmember_records WHERE project_id = $1 AND account_id = $2',
      [projectId, accountId],
    );
    if (!rows.length) throw new ApiRuleError('Esa cuenta no participa en el proyecto', HttpStatus.NOT_FOUND);
    if (rows[0].role === 'OWNER') throw new ApiRuleError('No puedes quitar al propietario', HttpStatus.BAD_REQUEST);
    await this.db.pool.query('DELETE FROM projectmember_records WHERE id = $1', [rows[0].id]);
    const still = await this.db.pool.query(
      `SELECT 1 FROM projectmember_records pm
       JOIN project_records p ON p.id = pm.project_id
       WHERE pm.account_id = $1 AND p.workspace_id = $2 AND p.id <> $3 LIMIT 1`,
      [accountId, project.workspace_id, projectId],
    );
    if (!still.rows.length) {
      await this.db.pool.query(
        `DELETE FROM membership_records WHERE workspace_id = $1 AND account_id = $2 AND role <> 'OWNER'`,
        [project.workspace_id, accountId],
      );
    }
    await this.clients.notify([accountId], `Ya no tienes acceso al proyecto «${project.name}»`);
    await this.recordAudit(projectId, actorId, `MEMBER_REVOKED:${accountId}`);
  }

  async revokeInvitation(projectId: string, actorId: string, invitationId: string) {
    const { role } = await this.getProjectWithRole(projectId, actorId);
    if (role !== 'OWNER') throw new ApiRuleError('Tu rol no permite esta acción', HttpStatus.FORBIDDEN);
    const { rows } = await this.db.pool.query(
      'UPDATE invitation_records SET revoked = true WHERE id = $1 AND project_id = $2 RETURNING email',
      [invitationId, projectId],
    );
    if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    await this.recordAudit(projectId, actorId, `INVITATION_REVOKED:${rows[0].email}`);
  }

  async listAudit(projectId: string, actorId: string) {
    await this.getProjectWithRole(projectId, actorId);
    const { rows } = await this.db.pool.query(
      'SELECT id, actor_id, action, created_at FROM auditlog_records WHERE project_id = $1 ORDER BY created_at DESC LIMIT 200',
      [projectId],
    );
    const people = await this.clients.lookupAccounts(rows.map((r) => r.actor_id));
    return rows.map((r) => ({
      id: r.id,
      actorId: r.actor_id,
      actorName: people[r.actor_id]?.name || 'Cuenta',
      action: r.action,
      createdAt: this.iso(r.created_at),
    }));
  }

  // ==================== STORAGE & PLANS ====================

  async reserveStorage(projectId: string, accountId: string, bytes: number) {
    const { project, role } = await this.getProjectWithRole(projectId, accountId);
    if (role !== 'OWNER' && role !== 'EDITOR') throw new ApiRuleError('Tu rol no permite esta acción', HttpStatus.FORBIDDEN);
    requireEditable(project.status);
    const client = await this.db.pool.connect();
    try {
      await client.query('BEGIN');
      const { rows } = await client.query('SELECT * FROM workspace_records WHERE id = $1 FOR UPDATE', [project.workspace_id]);
      if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
      const ws = rows[0];
      const plan = planOf(ws.plan);
      validFileSize(bytes, plan);
      validQuota(Number(ws.used_bytes), Number(ws.reserved_bytes), bytes, Number(ws.max_bytes));
      await client.query('UPDATE workspace_records SET used_bytes = used_bytes + $1 WHERE id = $2', [bytes, ws.id]);
      await client.query('COMMIT');
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  }

  async releaseStorage(projectId: string, bytes: number) {
    if (bytes <= 0) return;
    const { rows } = await this.db.pool.query('SELECT workspace_id FROM project_records WHERE id = $1', [projectId]);
    if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    await this.db.pool.query(
      'UPDATE workspace_records SET used_bytes = GREATEST(0, used_bytes - $1) WHERE id = $2',
      [bytes, rows[0].workspace_id],
    );
  }

  async extendPlan(workspaceId: string, planId: string, paymentId: string) {
    if (!paymentId || !paymentId.trim()) throw new ApiRuleError('Pago requerido', HttpStatus.BAD_REQUEST);
    const plan = planOf(planId);
    if (plan.priceCents <= 0) throw new ApiRuleError('El plan Free no requiere pago', HttpStatus.BAD_REQUEST);

    const client = await this.db.pool.connect();
    try {
      await client.query('BEGIN');
      const { rows } = await client.query('SELECT * FROM workspace_records WHERE id = $1 FOR UPDATE', [workspaceId]);
      if (!rows.length) throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
      const ws = rows[0];

      const ext = await client.query('SELECT id FROM planextension_records WHERE id = $1', [paymentId]);
      let finalPlan = ws.plan;
      let finalExpiry = ws.plan_expires_at ? new Date(ws.plan_expires_at) : null;

      if (!ext.rows.length) {
        const now = new Date();
        const base = finalExpiry && finalExpiry.getTime() > now.getTime() ? finalExpiry : now;
        finalExpiry = new Date(base.getTime() + BILLING_PERIOD_DAYS * 24 * 3600 * 1000);
        finalPlan = plan.id;
        await client.query(
          `UPDATE workspace_records SET plan = $1, max_bytes = $2, max_projects = $3, plan_expires_at = $4 WHERE id = $5`,
          [plan.id, plan.maxStorageBytes, plan.maxActiveProjects, finalExpiry, workspaceId],
        );
        await client.query(
          `INSERT INTO planextension_records (id, workspace_id, plan, applied_at) VALUES ($1, $2, $3, $4)`,
          [paymentId, workspaceId, plan.id, now],
        );
      }
      await client.query('COMMIT');
      return { workspaceId, plan: finalPlan, planExpiresAt: this.iso(finalExpiry) };
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  }
}
