import {
  Controller,
  Get,
  Post,
  Patch,
  Delete,
  Param,
  Body,
  Headers,
  Query,
  HttpException,
  HttpStatus,
} from '@nestjs/common';
import { FeedbackService } from '../application/feedback.service';
import { InternalClientsService } from '../infrastructure/clients.service';
import { DbService } from '../infrastructure/db.service';

@Controller()
export class FeedbackController {
  constructor(
    private readonly feedback: FeedbackService,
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

  @Get('/actuator/health')
  async health() {
    await this.db.pool.query('SELECT 1');
    return { status: 'UP', service: 'servicio-revisiones', runtime: 'NestJS (TypeScript)' };
  }

  @Get('/v3/api-docs')
  openApi() {
    return {
      openapi: '3.0.3',
      info: {
        title: 'FrameNote · Servicio de Revisiones (NestJS)',
        version: '2.0.0',
        description: 'Anotaciones cuadro por cuadro, trazos vectoriales y comentarios en PostgreSQL.',
      },
      paths: {
        '/api/versions/{vid}/annotations': { get: { summary: 'Listar observaciones' }, post: { summary: 'Crear observación' } },
        '/api/annotations/{aid}/comments': { get: { summary: 'Listar hilos' }, post: { summary: 'Comentar observación' } },
        '/api/annotations/{aid}/status': { patch: { summary: 'Cambiar estado de observación' } },
        '/api/annotations/{aid}': { delete: { summary: 'Eliminar observación' } },
        '/api/projects/{pid}/review-summary': { get: { summary: 'Resumen de avance de revisión' } },
      },
    };
  }

  @Post('/api/versions/:vid/annotations')
  annotate(
    @Param('vid') vid: string,
    @Body() body: { timestampMs: number; x?: number | null; y?: number | null; text?: string | null; geometryJson?: string | null },
    @Headers('x-account-id') accountId?: string,
  ) {
    return this.feedback.annotate(vid, this.requireAccount(accountId), body?.timestampMs ?? 0, body?.x, body?.y, body?.text, body?.geometryJson);
  }

  @Get('/api/versions/:vid/annotations')
  annotations(@Param('vid') vid: string, @Headers('x-account-id') accountId?: string) {
    return this.feedback.list(vid, this.requireAccount(accountId));
  }

  @Post('/api/annotations/:aid/comments')
  comment(
    @Param('aid') aid: string,
    @Body() body: { text: string },
    @Headers('x-account-id') accountId?: string,
  ) {
    return this.feedback.comment(aid, this.requireAccount(accountId), body?.text);
  }

  @Get('/api/annotations/:aid/comments')
  comments(@Param('aid') aid: string, @Headers('x-account-id') accountId?: string) {
    return this.feedback.comments(aid, this.requireAccount(accountId));
  }

  @Patch('/api/annotations/:aid/status')
  status(
    @Param('aid') aid: string,
    @Body() body: { state: string },
    @Headers('x-account-id') accountId?: string,
  ) {
    return this.feedback.changeStatus(aid, this.requireAccount(accountId), body?.state);
  }

  @Delete('/api/annotations/:aid')
  async remove(@Param('aid') aid: string, @Headers('x-account-id') accountId?: string) {
    await this.feedback.delete(aid, this.requireAccount(accountId));
    return { deleted: true };
  }

  @Get('/api/projects/:pid/review-summary')
  summary(@Param('pid') pid: string, @Headers('x-account-id') accountId?: string) {
    return this.feedback.summaryForActor(pid, this.requireAccount(accountId));
  }

  @Get('/internal/projects/:pid/review-summary')
  internalSummary(@Param('pid') pid: string, @Headers('x-internal-token') token?: string) {
    this.requireInternal(token);
    return this.feedback.summaryInternal(pid);
  }

  @Get('/internal/versions/:vid/annotations')
  internalAnnotations(
    @Param('vid') vid: string,
    @Query('accountId') accountId: string,
    @Headers('x-internal-token') token?: string,
  ) {
    this.requireInternal(token);
    return this.feedback.list(vid, accountId);
  }
}
