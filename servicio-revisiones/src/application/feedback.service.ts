import { Injectable, HttpStatus } from '@nestjs/common';
import { randomUUID } from 'crypto';
import { DbService } from '../infrastructure/db.service';
import { InternalClientsService, VersionInfo } from '../infrastructure/clients.service';
import {
  ApiRuleError,
  MAX_TEXT_LENGTH,
  validCoordinates,
  validFeedbackTransition,
  validText,
  validTimestamp,
  validateGeometryJson,
} from '../domain/rules';

export interface AnnotationView {
  id: string;
  versionId: string;
  authorId: string;
  authorName: string;
  timestampMs: number;
  x: number | null;
  y: number | null;
  text: string | null;
  geometryJson: string | null;
  status: string;
  createdAt: string;
}

export interface CommentView {
  id: string;
  annotationId: string;
  authorId: string;
  authorName: string;
  text: string;
  createdAt: string;
}

export interface VideoReview {
  videoId: string;
  videoTitle: string;
  versionId: string;
  version: number;
  open: number;
  inProgress: number;
  resolved: number;
}

export interface ReviewSummary {
  open: number;
  inProgress: number;
  resolved: number;
  unresolved: number;
  total: number;
  progress: number;
  videos: VideoReview[];
}

@Injectable()
export class FeedbackService {
  constructor(
    private readonly db: DbService,
    private readonly clients: InternalClientsService,
  ) {}

  async annotate(
    versionId: string,
    actor: string,
    timestampMs: number,
    x: number | null | undefined,
    y: number | null | undefined,
    text: string | null | undefined,
    geometryJson: string | null | undefined,
  ): Promise<AnnotationView> {
    const version = await this.clients.versionContext(versionId, actor);
    this.allow(version, ['OWNER', 'EDITOR', 'REVIEWER']);
    this.requireCurrent(version);
    if (version.status !== 'AVAILABLE') {
      throw new ApiRuleError('Versión no disponible', HttpStatus.BAD_REQUEST);
    }
    validTimestamp(Number(timestampMs), Number(version.durationMs));
    validCoordinates(x, y);

    const hasText = typeof text === 'string' && text.trim().length > 0;
    const hasDrawing = typeof geometryJson === 'string' && geometryJson.trim().length > 0;
    if (!hasText && !hasDrawing) {
      throw new ApiRuleError('Incluye texto o un dibujo', HttpStatus.BAD_REQUEST);
    }
    if (hasText && text!.length > MAX_TEXT_LENGTH) {
      throw new ApiRuleError('El comentario es demasiado largo', HttpStatus.BAD_REQUEST);
    }
    if (hasDrawing) {
      validateGeometryJson(geometryJson!);
    }

    const id = randomUUID();
    const createdAt = new Date();
    const cleanText = hasText ? text!.trim() : null;
    const cleanGeom = hasDrawing ? geometryJson! : null;
    const xVal = x !== null && x !== undefined ? Number(x) : null;
    const yVal = y !== null && y !== undefined ? Number(y) : null;

    await this.db.pool.query(
      `INSERT INTO annotation_records (id, version_id, author_id, timestamp_ms, x, y, text, geometry_json, status, created_at)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 'PENDING', $9)`,
      [id, versionId, actor, Math.trunc(timestampMs), xVal, yVal, cleanText, cleanGeom, createdAt],
    );

    const names = await this.clients.lookupNames([actor]);
    const author = names[actor] || 'Cuenta';
    const members = await this.clients.members(version.projectId, actor);
    const recipients = members
      .filter((m) => m.accountId !== actor && (m.role === 'OWNER' || m.role === 'EDITOR'))
      .map((m) => m.accountId);

    await this.clients.notify(
      recipients,
      `${author} dejó una observación en el segundo ${Math.floor(timestampMs / 1000)} de la versión ${version.version}`,
      `/versions/${versionId}`,
    );
    await this.clients.recordAudit(version.projectId, actor, `ANNOTATION_CREATED:${id}`);

    return {
      id,
      versionId,
      authorId: actor,
      authorName: author,
      timestampMs: Math.trunc(timestampMs),
      x: xVal,
      y: yVal,
      text: cleanText,
      geometryJson: cleanGeom,
      status: 'PENDING',
      createdAt: createdAt.toISOString(),
    };
  }

  async list(versionId: string, actor: string): Promise<AnnotationView[]> {
    await this.clients.versionContext(versionId, actor);
    const { rows } = await this.db.pool.query(
      `SELECT id, version_id, author_id, timestamp_ms, x, y, text, geometry_json, status, created_at
       FROM annotation_records
       WHERE version_id = $1 AND status <> 'DELETED'
       ORDER BY timestamp_ms ASC, created_at ASC`,
      [versionId],
    );
    const names = await this.clients.lookupNames(rows.map((r) => r.author_id));
    return rows.map((r) => this.mapAnnotation(r, names));
  }

  async comment(annotationId: string, actor: string, text: string): Promise<CommentView> {
    const ann = await this.findAnnotation(annotationId);
    const version = await this.clients.versionContext(ann.version_id, actor);
    this.allow(version, ['OWNER', 'EDITOR', 'REVIEWER']);
    this.requireCurrent(version);

    const cleanText = validText(text);
    const id = randomUUID();
    const createdAt = new Date();
    await this.db.pool.query(
      `INSERT INTO comment_records (id, annotation_id, author_id, text, created_at)
       VALUES ($1, $2, $3, $4, $5)`,
      [id, annotationId, actor, cleanText, createdAt],
    );

    const names = await this.clients.lookupNames([actor]);
    const author = names[actor] || 'Cuenta';
    if (ann.author_id !== actor) {
      const preview = cleanText.length <= 80 ? cleanText : `${cleanText.slice(0, 77)}…`;
      await this.clients.notify(
        [ann.author_id],
        `${author} respondió tu observación: «${preview}»`,
        `/versions/${ann.version_id}`,
      );
    }
    await this.clients.recordAudit(version.projectId, actor, `COMMENT_CREATED:${id}`);

    return {
      id,
      annotationId,
      authorId: actor,
      authorName: author,
      text: cleanText,
      createdAt: createdAt.toISOString(),
    };
  }

  async comments(annotationId: string, actor: string): Promise<CommentView[]> {
    const ann = await this.findAnnotation(annotationId);
    await this.clients.versionContext(ann.version_id, actor);
    const { rows } = await this.db.pool.query(
      `SELECT id, annotation_id, author_id, text, created_at
       FROM comment_records
       WHERE annotation_id = $1
       ORDER BY created_at ASC`,
      [annotationId],
    );
    const names = await this.clients.lookupNames(rows.map((r) => r.author_id));
    return rows.map((r) => ({
      id: r.id,
      annotationId: r.annotation_id,
      authorId: r.author_id,
      authorName: names[r.author_id] || 'Cuenta',
      text: r.text,
      createdAt: new Date(r.created_at).toISOString(),
    }));
  }

  async changeStatus(annotationId: string, actor: string, next: string): Promise<AnnotationView> {
    const ann = await this.findAnnotation(annotationId);
    const version = await this.clients.versionContext(ann.version_id, actor);
    this.allow(version, ['OWNER', 'EDITOR']);
    this.requireCurrent(version);
    validFeedbackTransition(ann.status, next);

    await this.db.pool.query(`UPDATE annotation_records SET status = $1 WHERE id = $2`, [next, annotationId]);
    ann.status = next;

    if (ann.author_id !== actor) {
      const actorNames = await this.clients.lookupNames([actor]);
      const who = actorNames[actor] || 'Cuenta';
      const verb =
        next === 'RESOLVED'
          ? 'resolvió'
          : next === 'IN_PROGRESS'
            ? 'está atendiendo'
            : next === 'REOPENED'
              ? 'reabrió'
              : 'actualizó';
      await this.clients.notify(
        [ann.author_id],
        `${who} ${verb} tu observación del segundo ${Math.floor(Number(ann.timestamp_ms) / 1000)}`,
        `/versions/${ann.version_id}`,
      );
    }
    await this.clients.recordAudit(version.projectId, actor, `ANNOTATION_${next}:${annotationId}`);
    const names = await this.clients.lookupNames([ann.author_id]);
    return this.mapAnnotation(ann, names);
  }

  async delete(annotationId: string, actor: string): Promise<void> {
    const ann = await this.findAnnotation(annotationId);
    const version = await this.clients.versionContext(ann.version_id, actor);
    if (actor === ann.author_id) {
      this.allow(version, ['OWNER', 'EDITOR', 'REVIEWER']);
    } else {
      this.allow(version, ['OWNER']);
    }
    this.requireCurrent(version);
    await this.db.pool.query(`UPDATE annotation_records SET status = 'DELETED' WHERE id = $1`, [annotationId]);
    await this.clients.recordAudit(version.projectId, actor, `ANNOTATION_DELETED:${annotationId}`);
  }

  async summaryForActor(projectId: string, actor: string): Promise<ReviewSummary> {
    await this.clients.members(projectId, actor);
    return this.summaryInternal(projectId);
  }

  async summaryInternal(projectId: string): Promise<ReviewSummary> {
    const latest = await this.clients.latestVersions(projectId);
    const videos: VideoReview[] = [];
    let open = 0;
    let inProgress = 0;
    let resolved = 0;

    for (const v of latest) {
      const { rows } = await this.db.pool.query(
        `SELECT status FROM annotation_records WHERE version_id = $1`,
        [v.versionId],
      );
      let o = 0;
      let p = 0;
      let r = 0;
      for (const row of rows) {
        if (row.status === 'PENDING' || row.status === 'REOPENED') o++;
        else if (row.status === 'IN_PROGRESS') p++;
        else if (row.status === 'RESOLVED') r++;
      }
      videos.push({
        videoId: v.videoId,
        videoTitle: v.videoTitle,
        versionId: v.versionId,
        version: v.version,
        open: o,
        inProgress: p,
        resolved: r,
      });
      open += o;
      inProgress += p;
      resolved += r;
    }

    const total = open + inProgress + resolved;
    const progress = total === 0 ? 100 : Math.round((resolved * 100) / total);
    return { open, inProgress, resolved, unresolved: open + inProgress, total, progress, videos };
  }

  private async findAnnotation(id: string): Promise<any> {
    const { rows } = await this.db.pool.query(
      `SELECT id, version_id, author_id, timestamp_ms, x, y, text, geometry_json, status, created_at
       FROM annotation_records WHERE id = $1`,
      [id],
    );
    if (rows.length === 0 || rows[0].status === 'DELETED') {
      throw new ApiRuleError('Recurso no encontrado', HttpStatus.NOT_FOUND);
    }
    return rows[0];
  }

  private allow(version: VersionInfo, roles: string[]): void {
    if (!version.role) {
      throw new ApiRuleError('Sin acceso al proyecto', HttpStatus.FORBIDDEN);
    }
    if (!roles.includes(version.role)) {
      throw new ApiRuleError('Tu rol no permite esta acción', HttpStatus.FORBIDDEN);
    }
  }

  private requireCurrent(version: VersionInfo): void {
    if (!version.editable) {
      throw new ApiRuleError('Proyecto no editable: está aprobado o archivado', HttpStatus.BAD_REQUEST);
    }
    if (!version.latest) {
      throw new ApiRuleError('La versión anterior es de solo lectura', HttpStatus.BAD_REQUEST);
    }
  }

  private mapAnnotation(row: any, names: Record<string, string>): AnnotationView {
    return {
      id: row.id,
      versionId: row.version_id,
      authorId: row.author_id,
      authorName: names[row.author_id] || 'Cuenta',
      timestampMs: Number(row.timestamp_ms),
      x: row.x === null || row.x === undefined ? null : Number(row.x),
      y: row.y === null || row.y === undefined ? null : Number(row.y),
      text: row.text ?? null,
      geometryJson: row.geometry_json ?? null,
      status: row.status,
      createdAt: new Date(row.created_at).toISOString(),
    };
  }
}
