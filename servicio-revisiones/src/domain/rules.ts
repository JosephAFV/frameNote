import { HttpException, HttpStatus } from '@nestjs/common';

export const MAX_TEXT_LENGTH = 2000;
export const MAX_GEOMETRY_LENGTH = 200_000;
const MAX_PATHS = 200;
const MAX_POINTS = 5000;

export class ApiRuleError extends HttpException {
  constructor(message: string, status: HttpStatus = HttpStatus.BAD_REQUEST) {
    super({ error: message }, status);
  }
}

export function validTimestamp(ms: number, durationMs: number): void {
  if (!Number.isFinite(ms) || !Number.isFinite(durationMs) || durationMs <= 0 || ms < 0 || ms >= durationMs) {
    throw new ApiRuleError('Instante fuera de la duración del video', HttpStatus.BAD_REQUEST);
  }
}

export function validCoordinates(x: number | null | undefined, y: number | null | undefined): void {
  const hasX = x !== null && x !== undefined;
  const hasY = y !== null && y !== undefined;
  if (hasX !== hasY) {
    throw new ApiRuleError('Ambas coordenadas deben existir', HttpStatus.BAD_REQUEST);
  }
  if (hasX && (!Number.isFinite(x!) || !Number.isFinite(y!) || x! < 0 || x! > 1 || y! < 0 || y! > 1)) {
    throw new ApiRuleError('Coordenadas fuera de 0..1', HttpStatus.BAD_REQUEST);
  }
}

export function validText(value: string | null | undefined): string {
  if (typeof value !== 'string' || !value.trim() || value.length > MAX_TEXT_LENGTH) {
    throw new ApiRuleError(`El texto debe tener entre 1 y ${MAX_TEXT_LENGTH} caracteres`, HttpStatus.BAD_REQUEST);
  }
  return value.trim();
}

export function validFeedbackTransition(current: string, next: string): void {
  let ok = false;
  switch (current) {
    case 'PENDING':
      ok = next === 'IN_PROGRESS' || next === 'RESOLVED';
      break;
    case 'IN_PROGRESS':
      ok = next === 'RESOLVED';
      break;
    case 'RESOLVED':
      ok = next === 'REOPENED';
      break;
    case 'REOPENED':
      ok = next === 'IN_PROGRESS' || next === 'RESOLVED';
      break;
    default:
      ok = false;
  }
  if (!ok) {
    throw new ApiRuleError('Transición de observación inválida', HttpStatus.BAD_REQUEST);
  }
}

export function validateGeometryJson(geometryJson: string): void {
  if (geometryJson.length > MAX_GEOMETRY_LENGTH) {
    throw new ApiRuleError('El dibujo es demasiado grande', HttpStatus.BAD_REQUEST);
  }
  let root: any;
  try {
    root = JSON.parse(geometryJson);
  } catch {
    throw new ApiRuleError('El dibujo no tiene un formato válido', HttpStatus.BAD_REQUEST);
  }
  const paths = root?.paths;
  if (!Array.isArray(paths) || paths.length === 0 || paths.length > MAX_PATHS) {
    throw new ApiRuleError('El dibujo no tiene trazos válidos', HttpStatus.BAD_REQUEST);
  }
  let points = 0;
  for (const path of paths) {
    if (!Array.isArray(path) || path.length < 2) {
      throw new ApiRuleError('Cada trazo necesita al menos dos puntos', HttpStatus.BAD_REQUEST);
    }
    for (const point of path) {
      if (!Array.isArray(point) || point.length !== 2) {
        throw new ApiRuleError('Punto de dibujo inválido', HttpStatus.BAD_REQUEST);
      }
      for (const value of point) {
        if (typeof value !== 'number' || !Number.isFinite(value) || value < 0 || value > 1) {
          throw new ApiRuleError('Las coordenadas del dibujo deben estar entre 0 y 1', HttpStatus.BAD_REQUEST);
        }
      }
      if (++points > MAX_POINTS) {
        throw new ApiRuleError('El dibujo tiene demasiados puntos', HttpStatus.BAD_REQUEST);
      }
    }
  }
  if (root?.colors !== undefined) {
    if (!Array.isArray(root.colors) || root.colors.length > paths.length) {
      throw new ApiRuleError('Colores de dibujo inválidos', HttpStatus.BAD_REQUEST);
    }
    for (const color of root.colors) {
      if (typeof color !== 'string' || !/^#[0-9a-fA-F]{6}$/.test(color)) {
        throw new ApiRuleError('Color de trazo inválido', HttpStatus.BAD_REQUEST);
      }
    }
  }
}
