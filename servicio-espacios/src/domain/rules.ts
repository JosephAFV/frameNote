import { HttpException, HttpStatus } from '@nestjs/common';

export const MiB = 1024 * 1024;
export const BILLING_PERIOD_DAYS = 30;
export const MAX_NAME_LENGTH = 120;
export const MAX_DESCRIPTION_LENGTH = 1000;

export interface PlanSpec {
  id: 'FREE' | 'PRO' | 'STUDIO';
  displayName: string;
  priceCents: number;
  maxStorageBytes: number;
  maxActiveProjects: number;
  maxFileBytes: number;
  rank: number;
}

export const PLANS: Record<'FREE' | 'PRO' | 'STUDIO', PlanSpec> = {
  FREE: {
    id: 'FREE',
    displayName: 'Free',
    priceCents: 0,
    maxStorageBytes: 250 * MiB,
    maxActiveProjects: 1,
    maxFileBytes: 250 * MiB,
    rank: 0,
  },
  PRO: {
    id: 'PRO',
    displayName: 'Pro',
    priceCents: 999,
    maxStorageBytes: 50 * 1024 * MiB,
    maxActiveProjects: 10,
    maxFileBytes: 2048 * MiB,
    rank: 1,
  },
  STUDIO: {
    id: 'STUDIO',
    displayName: 'Studio',
    priceCents: 2999,
    maxStorageBytes: 200 * 1024 * MiB,
    maxActiveProjects: 50,
    maxFileBytes: 2048 * MiB,
    rank: 2,
  },
};

export const PROJECT_STATE_LABELS: Record<string, string> = {
  DRAFT: 'Borrador',
  EDITING: 'En edición',
  IN_REVIEW: 'En revisión',
  CHANGES_REQUESTED: 'Cambios solicitados',
  APPROVED: 'Aprobado',
  ARCHIVED: 'Archivado',
};

export const PROJECT_TRANSITIONS: Array<{ from: string; to: string; roles: string[] }> = [
  { from: 'DRAFT', to: 'EDITING', roles: ['OWNER', 'EDITOR'] },
  { from: 'CHANGES_REQUESTED', to: 'EDITING', roles: ['OWNER', 'EDITOR'] },
  { from: 'EDITING', to: 'IN_REVIEW', roles: ['OWNER', 'EDITOR'] },
  { from: 'IN_REVIEW', to: 'CHANGES_REQUESTED', roles: ['OWNER', 'REVIEWER'] },
  { from: 'IN_REVIEW', to: 'APPROVED', roles: ['OWNER', 'REVIEWER'] },
  { from: 'APPROVED', to: 'ARCHIVED', roles: ['OWNER'] },
  { from: 'APPROVED', to: 'EDITING', roles: ['OWNER'] },
  { from: 'ARCHIVED', to: 'APPROVED', roles: ['OWNER'] },
];

export class ApiRuleError extends HttpException {
  constructor(message: string, status: HttpStatus = HttpStatus.BAD_REQUEST) {
    super({ error: message }, status);
  }
}

export function planOf(value?: string | null): PlanSpec {
  if (!value) return PLANS.FREE;
  const key = value.trim().toUpperCase() as keyof typeof PLANS;
  if (!PLANS[key]) {
    throw new ApiRuleError('Plan no reconocido', HttpStatus.BAD_REQUEST);
  }
  return PLANS[key];
}

export function validName(value: string | null | undefined, field: string): string {
  if (typeof value !== 'string' || !value.trim() || value.trim().length > MAX_NAME_LENGTH) {
    throw new ApiRuleError(`${field} inválido: entre 1 y ${MAX_NAME_LENGTH} caracteres`, HttpStatus.BAD_REQUEST);
  }
  return value.trim();
}

export function normalizeEmail(email: string | null | undefined): string {
  if (!email) throw new ApiRuleError('Correo requerido', HttpStatus.BAD_REQUEST);
  const value = email.trim().toLowerCase();
  if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(value) || value.length > 254) {
    throw new ApiRuleError('Correo inválido', HttpStatus.BAD_REQUEST);
  }
  return value;
}

export function isEditable(state: string): boolean {
  return state !== 'APPROVED' && state !== 'ARCHIVED';
}

export function requireEditable(state: string): void {
  if (!isEditable(state)) {
    throw new ApiRuleError('Proyecto no editable: está aprobado o archivado', HttpStatus.BAD_REQUEST);
  }
}

export function validQuota(used: number, reserved: number, incoming: number, max: number): void {
  if (used < 0 || reserved < 0 || incoming <= 0 || max < 0 || used > max || reserved > max - used || incoming > max - used - reserved) {
    throw new ApiRuleError('Cuota de almacenamiento excedida. Mejora tu plan para subir más videos.', HttpStatus.BAD_REQUEST);
  }
}

export function validFileSize(size: number, plan: PlanSpec): void {
  if (size <= 0) throw new ApiRuleError('El archivo está vacío', HttpStatus.BAD_REQUEST);
  if (size > plan.maxFileBytes) {
    throw new ApiRuleError(
      `El archivo supera el máximo de ${Math.round(plan.maxFileBytes / MiB)} MiB del plan ${plan.displayName}`,
      HttpStatus.BAD_REQUEST,
    );
  }
}

export function validApproval(unresolvedNotes: number): void {
  if (unresolvedNotes > 0) {
    throw new ApiRuleError(
      `No se puede aprobar: queda${unresolvedNotes === 1 ? '' : 'n'} ${unresolvedNotes} ${
        unresolvedNotes === 1 ? 'observación' : 'observaciones'
      } sin resolver en la última versión. Resuélvelas o solicita cambios.`,
      HttpStatus.BAD_REQUEST,
    );
  }
}

export function validProjectTransition(current: string, next: string, role: string, hasAvailableVersion: boolean): void {
  const transition = PROJECT_TRANSITIONS.find((t) => t.from === current && t.to === next);
  if (!transition) {
    throw new ApiRuleError('Cambio de estado no permitido', HttpStatus.BAD_REQUEST);
  }
  if (!transition.roles.includes(role)) {
    throw new ApiRuleError('Tu rol no puede realizar este cambio de estado', HttpStatus.FORBIDDEN);
  }
  if (next === 'IN_REVIEW' && !hasAvailableVersion) {
    throw new ApiRuleError('Sube al menos una versión antes de enviar a revisión', HttpStatus.BAD_REQUEST);
  }
}

export function todayIsoDate(): string {
  return new Date().toISOString().slice(0, 10);
}

export function isOverdue(dueDate: string | null, status: string, today: string): boolean {
  return Boolean(dueDate && dueDate < today && status !== 'APPROVED' && status !== 'ARCHIVED');
}
