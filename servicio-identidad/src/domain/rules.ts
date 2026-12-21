import { HttpException, HttpStatus } from '@nestjs/common';

export const MAX_NAME_LENGTH = 120;
export const MIN_PASSWORD_LENGTH = 8;

export class ApiRuleError extends HttpException {
  constructor(message: string, status: HttpStatus = HttpStatus.BAD_REQUEST) {
    super({ error: message }, status);
  }
}

export function normalizeEmail(email: string | null | undefined): string {
  if (!email) throw new ApiRuleError('Correo requerido', HttpStatus.BAD_REQUEST);
  const value = email.trim().toLowerCase();
  if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(value) || value.length > 254) {
    throw new ApiRuleError('Correo inválido', HttpStatus.BAD_REQUEST);
  }
  return value;
}

export function validName(value: string | null | undefined, field = 'Nombre'): string {
  if (typeof value !== 'string' || !value.trim() || value.trim().length > MAX_NAME_LENGTH) {
    throw new ApiRuleError(`${field} inválido: entre 1 y ${MAX_NAME_LENGTH} caracteres`, HttpStatus.BAD_REQUEST);
  }
  return value.trim();
}

export function validPassword(password: string | null | undefined): void {
  if (typeof password !== 'string' || password.length < MIN_PASSWORD_LENGTH || password.length > 128) {
    throw new ApiRuleError(`La contraseña debe tener entre ${MIN_PASSWORD_LENGTH} y 128 caracteres`, HttpStatus.BAD_REQUEST);
  }
}

export function parseCookie(cookieHeader: string | undefined, name: string): string | null {
  if (!cookieHeader) return null;
  for (const part of cookieHeader.split(';')) {
    const idx = part.indexOf('=');
    if (idx === -1) continue;
    const k = part.slice(0, idx).trim();
    if (k === name) return decodeURIComponent(part.slice(idx + 1).trim());
  }
  return null;
}
