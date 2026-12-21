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
import { EspaciosService } from '../application/espacios.service';
import { InternalClientsService } from '../infrastructure/clients.service';
import { DbService } from '../infrastructure/db.service';

@Controller()
export class EspaciosController {
  constructor(
    private readonly service: EspaciosService,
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
    return { status: 'UP', service: 'servicio-espacios', runtime: 'NestJS (TypeScript)' };
  }

  @Get('/v3/api-docs')
  openApi() {
    return {
      openapi: '3.0.3',
      info: {
        title: 'FrameNote · Servicio de Espacios y Proyectos (NestJS)',
        version: '2.0.0',
        description: 'Gestión de espacios, proyectos, miembros, cuotas de almacenamiento y auditoría en PostgreSQL.',
      },
      paths: {
        '/api/workspace-access': { get: { summary: 'Espacios accesibles' } },
        '/api/workspaces/{wid}/usage': { get: { summary: 'Uso y límites del plan' } },
        '/api/projects': { get: { summary: 'Panel de proyectos de la cuenta' } },
        '/api/workspaces/{wid}/projects': { get: { summary: 'Listar proyectos' }, post: { summary: 'Crear proyecto' } },
        '/api/projects/{pid}/status': { patch: { summary: 'Cambiar estado del proyecto' } },
        '/api/projects/{pid}/members': { get: { summary: 'Miembros e invitaciones' }, post: { summary: 'Invitar miembro' } },
      },
    };
  }

  // ==================== EXTERNAL API ====================

  @Get('/api/workspace-access')
  workspaceAccess(@Headers('x-account-id') accountId?: string) {
    return this.service.accessibleWorkspaces(this.requireAccount(accountId));
  }

  @Get('/api/workspaces/:wid/usage')
  usage(@Param('wid') wid: string, @Headers('x-account-id') accountId?: string) {
    return this.service.usage(wid, this.requireAccount(accountId));
  }

  @Post('/api/workspaces/:wid/projects')
  createProject(@Param('wid') wid: string, @Body() body: any, @Headers('x-account-id') accountId?: string) {
    return this.service.createProject(wid, this.requireAccount(accountId), body);
  }

  @Get('/api/projects')
  dashboard(@Headers('x-account-id') accountId?: string) {
    return this.service.dashboard(this.requireAccount(accountId));
  }

  @Get('/api/workspaces/:wid/projects')
  listProjects(@Param('wid') wid: string, @Headers('x-account-id') accountId?: string) {
    return this.service.listProjects(wid, this.requireAccount(accountId));
  }

  @Patch('/api/projects/:pid')
  updateDetails(@Param('pid') pid: string, @Body() body: any, @Headers('x-account-id') accountId?: string) {
    return this.service.updateProjectDetails(pid, this.requireAccount(accountId), body);
  }

  @Get('/api/projects/:pid/access')
  projectAccess(@Param('pid') pid: string, @Headers('x-account-id') accountId?: string) {
    return this.service.projectAccess(pid, this.requireAccount(accountId));
  }

  @Patch('/api/projects/:pid/status')
  changeState(@Param('pid') pid: string, @Body() body: { state: string }, @Headers('x-account-id') accountId?: string) {
    return this.service.changeState(pid, this.requireAccount(accountId), body?.state);
  }

  @Get('/api/projects/:pid/members')
  members(@Param('pid') pid: string, @Headers('x-account-id') accountId?: string) {
    return this.service.members(pid, this.requireAccount(accountId));
  }

  @Post('/api/projects/:pid/members')
  invite(@Param('pid') pid: string, @Body() body: { email: string; role: string }, @Headers('x-account-id') accountId?: string) {
    return this.service.inviteMember(pid, this.requireAccount(accountId), body?.email, body?.role);
  }

  @Delete('/api/projects/:pid/members/:accountId')
  async revokeMember(
    @Param('pid') pid: string,
    @Param('accountId') targetId: string,
    @Headers('x-account-id') accountId?: string,
  ) {
    await this.service.revokeMember(pid, this.requireAccount(accountId), targetId);
    return { revoked: true };
  }

  @Delete('/api/projects/:pid/invitations/:invitationId')
  async revokeInvitation(
    @Param('pid') pid: string,
    @Param('invitationId') invitationId: string,
    @Headers('x-account-id') accountId?: string,
  ) {
    await this.service.revokeInvitation(pid, this.requireAccount(accountId), invitationId);
    return { revoked: true };
  }

  @Post('/api/invitations/accept')
  accept(@Body() body: { token: string }, @Headers('x-account-id') accountId?: string) {
    return this.service.acceptInvitation(body?.token, this.requireAccount(accountId));
  }

  @Delete('/api/projects/:pid')
  async deleteProject(@Param('pid') pid: string, @Headers('x-account-id') accountId?: string) {
    await this.service.deleteProject(pid, this.requireAccount(accountId));
    return { deleted: true };
  }

  @Get('/api/projects/:pid/audit')
  audit(@Param('pid') pid: string, @Headers('x-account-id') accountId?: string) {
    return this.service.listAudit(pid, this.requireAccount(accountId));
  }

  // ==================== INTERNAL API ====================

  @Post('/internal/workspaces')
  internalCreateWorkspace(@Body() body: { ownerId: string; ownerName: string }, @Headers('x-internal-token') token?: string) {
    this.requireInternal(token);
    return this.service.createPersonalWorkspace(body?.ownerId, body?.ownerName);
  }

  @Post('/internal/invitations/accept')
  async internalAccept(@Body() body: { token: string; accountId: string }, @Headers('x-internal-token') token?: string) {
    this.requireInternal(token);
    const res = await this.service.acceptInvitation(body?.token, body?.accountId);
    return { projectId: res.project.id };
  }

  @Get('/internal/projects/:pid/context')
  internalContext(@Param('pid') pid: string, @Query('accountId') accountId: string, @Headers('x-internal-token') token?: string) {
    this.requireInternal(token);
    return this.service.projectContext(pid, accountId);
  }

  @Post('/internal/projects/:pid/storage/reserve')
  async internalReserve(
    @Param('pid') pid: string,
    @Body() body: { accountId: string; bytes: number },
    @Headers('x-internal-token') token?: string,
  ) {
    this.requireInternal(token);
    await this.service.reserveStorage(pid, body?.accountId, Number(body?.bytes || 0));
    return { reserved: true };
  }

  @Post('/internal/projects/:pid/storage/release')
  async internalRelease(
    @Param('pid') pid: string,
    @Body() body: { bytes: number },
    @Headers('x-internal-token') token?: string,
  ) {
    this.requireInternal(token);
    await this.service.releaseStorage(pid, Number(body?.bytes || 0));
    return { released: true };
  }

  @Post('/internal/projects/:pid/audit')
  async internalAudit(
    @Param('pid') pid: string,
    @Body() body: { actorId: string; action: string },
    @Headers('x-internal-token') token?: string,
  ) {
    this.requireInternal(token);
    await this.service.recordAudit(pid, body?.actorId, body?.action);
    return { recorded: true };
  }

  @Get('/internal/workspaces/:wid/owner')
  internalOwner(@Param('wid') wid: string, @Query('accountId') accountId: string, @Headers('x-internal-token') token?: string) {
    this.requireInternal(token);
    return this.service.ownerWorkspace(wid, accountId);
  }

  @Post('/internal/workspaces/:wid/plan')
  internalExtendPlan(
    @Param('wid') wid: string,
    @Body() body: { plan: string; paymentId: string },
    @Headers('x-internal-token') token?: string,
  ) {
    this.requireInternal(token);
    return this.service.extendPlan(wid, body?.plan, body?.paymentId);
  }

  @Get('/internal/accounts/:accountId/plan')
  internalAccountPlan(
    @Param('accountId') accountId: string,
    @Query('workspaceId') workspaceId?: string,
    @Query('projectId') projectId?: string,
    @Headers('x-internal-token') token?: string,
  ) {
    this.requireInternal(token);
    return this.service.effectivePlan(accountId, workspaceId, projectId);
  }

  @Get('/internal/accounts/:accountId/dashboard')
  internalDashboard(@Param('accountId') accountId: string, @Headers('x-internal-token') token?: string) {
    this.requireInternal(token);
    return this.service.dashboard(accountId);
  }
}
