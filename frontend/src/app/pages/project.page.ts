import { CommonModule } from '@angular/common';
import { Component, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AdBannerComponent } from '../components/ad-banner.component';
import { ApiService } from '../core/api.service';
import { Project, ReviewSummary, VideoItem } from '../core/models';
import { ToastService } from '../core/toast.service';

@Component({
  selector: 'fn-project-page',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, AdBannerComponent],
  template: `
    @if (project(); as p) {
      <div class="page-header">
        <div>
          <div class="eyebrow"><a routerLink="/">← Proyectos</a> · Rol {{ role() }}</div>
          <h1>{{ p.name }}</h1>
          <p>
            <span class="badge primary">{{ p.status }}</span>
            @if (p.client) { <span style="margin-left: 8px;">Cliente: <strong>{{ p.client }}</strong></span> }
            @if (p.dueDate) { <span style="margin-left: 8px;">· Entrega: {{ p.dueDate }}</span> }
          </p>
        </div>
        @if (canEdit()) {
          <div class="actions-row">
            @for (st of availableTransitions(p.status); track st) {
              <button class="btn sm" [class.primary]="st === 'APPROVED' || st === 'IN_REVIEW'"
                      type="button" (click)="changeStatus(st)">
                Mover a {{ st }}
              </button>
            }
          </div>
        }
      </div>

      <fn-ad-banner [projectId]="p.id"></fn-ad-banner>

      <div class="tabs">
        <button class="tab-btn" [class.active]="tab() === 'videos'" (click)="tab.set('videos')">Videos y Avance</button>
        <button class="tab-btn" [class.active]="tab() === 'team'" (click)="loadTeam()">Equipo ({{ members().length }})</button>
        <button class="tab-btn" [class.active]="tab() === 'audit'" (click)="loadAudit()">Actividad</button>
        @if (role() === 'OWNER') {
          <button class="tab-btn" [class.active]="tab() === 'settings'" (click)="tab.set('settings')">Configuración</button>
        }
      </div>

      @if (tab() === 'videos') {
        @if (summary(); as sum) {
          <div class="card" style="margin-bottom: 16px;">
            <div style="display: flex; justify-content: space-between; margin-bottom: 8px;">
              <strong>Avance de revisión del proyecto: {{ sum.progress }}%</strong>
              <span class="muted">Pendientes: {{ sum.open }} · En curso: {{ sum.inProgress }} · Resueltas: {{ sum.resolved }}</span>
            </div>
            <div class="progress-track">
              <div class="progress-fill" [style.width.%]="sum.progress"></div>
            </div>
          </div>
        }

        @if (canEdit() && isProjectEditable(p.status)) {
          <form class="card" style="margin-bottom: 16px; display: flex; gap: 10px; align-items: center;" (ngSubmit)="createVideo()">
            <input class="input" name="videoTitle" [(ngModel)]="newVideoTitle" required placeholder="Título del nuevo entregable de video (ej. Corte Comercial 30s)...">
            <button class="btn primary" type="submit">+ Crear video</button>
          </form>
        }

        @if (videos().length === 0) {
          <div class="card" style="text-align: center; padding: 28px;">
            <p class="muted">Aún no hay videos en este proyecto. Crea uno arriba para subir versiones en MP4, WebM, MOV, MKV o AVI.</p>
          </div>
        } @else {
          <div class="grid-3">
            @for (v of videos(); track v.id) {
              <div class="card">
                <h3 style="margin: 0 0 8px;">{{ v.title }}</h3>
                @if (videoSummary(v.id); as vs) {
                  <div class="muted" style="font-size: 12px; margin-bottom: 12px;">
                    Última versión: v{{ vs.version }} · Abiertas: {{ vs.open }} · Resueltas: {{ vs.resolved }}
                  </div>
                  <div class="actions-row">
                    <a class="btn primary sm" [routerLink]="['/versions', vs.versionId]">▶ Sala de revisión</a>
                    <a class="btn sm" [routerLink]="['/videos', v.id]">Versiones / Subir</a>
                  </div>
                } @else {
                  <div class="muted" style="font-size: 12px; margin-bottom: 12px;">Sin versiones subidas todavía</div>
                  <a class="btn primary sm" [routerLink]="['/videos', v.id]">Subir primera versión</a>
                }
              </div>
            }
          </div>
        }
      }

      @if (tab() === 'team') {
        @if (role() === 'OWNER') {
          <form class="card" style="margin-bottom: 16px;" (ngSubmit)="invite()">
            <h3 style="margin-top: 0;">Invitar integrante por correo</h3>
            <div class="actions-row">
              <input class="input" style="max-width: 280px;" type="email" name="invEmail" [(ngModel)]="inviteEmail" required placeholder="colaborador&#64;correo.com">
              <select class="select" style="max-width: 160px;" name="invRole" [(ngModel)]="inviteRole">
                <option value="REVIEWER">Revisor (REVIEWER)</option>
                <option value="EDITOR">Editor (EDITOR)</option>
              </select>
              <button class="btn primary" type="submit">Invitar</button>
            </div>
          </form>
        }
        <div class="card">
          <h3 style="margin-top: 0;">Integrantes activos</h3>
          @for (m of members(); track m.accountId) {
            <div style="display: flex; justify-content: space-between; align-items: center; padding: 8px 0; border-bottom: 1px solid var(--border);">
              <div>
                <strong>{{ m.name }}</strong> <span class="muted">({{ m.email }})</span>
                <span class="badge" style="margin-left: 8px;">{{ m.role }}</span>
              </div>
              @if (role() === 'OWNER' && m.role !== 'OWNER') {
                <button class="btn danger sm" type="button" (click)="revoke(m.accountId)">Revocar</button>
              }
            </div>
          }
          @if (invitations().length > 0) {
            <h4>Invitaciones pendientes</h4>
            @for (inv of invitations(); track inv.id) {
              <div style="display: flex; justify-content: space-between; padding: 6px 0;">
                <span>{{ inv.email }} ({{ inv.role }})</span>
                @if (role() === 'OWNER') {
                  <button class="btn sm danger" type="button" (click)="cancelInvite(inv.id)">Cancelar</button>
                }
              </div>
            }
          }
        </div>
      }

      @if (tab() === 'audit') {
        <div class="card">
          <h3 style="margin-top: 0;">Bitácora de auditoría</h3>
          @for (a of auditEntries(); track a.id) {
            <div style="padding: 8px 0; border-bottom: 1px solid var(--border); font-size: 13px;">
              <strong>{{ a.actorName }}</strong> · <span class="mono">{{ a.action }}</span>
              <span class="muted" style="float: right;">{{ a.createdAt | date:'short' }}</span>
            </div>
          }
        </div>
      }

      @if (tab() === 'settings' && role() === 'OWNER') {
        <div class="card">
          <h3 style="margin-top: 0;">Editar datos del proyecto</h3>
          <form (ngSubmit)="saveDetails()">
            <div class="field"><label>Nombre</label><input class="input" name="n" [(ngModel)]="editName" required></div>
            <div class="field"><label>Cliente</label><input class="input" name="c" [(ngModel)]="editClient"></div>
            <div class="field"><label>Fecha de entrega</label><input class="input" type="date" name="d" [(ngModel)]="editDueDate"></div>
            <div class="field"><label>Descripción</label><textarea class="textarea" name="desc" [(ngModel)]="editDescription"></textarea></div>
            <div class="actions-row">
              <button class="btn primary" type="submit">Guardar cambios</button>
              <button class="btn danger" type="button" (click)="removeProject()">Eliminar proyecto</button>
            </div>
          </form>
        </div>
      }
    }
  `
})
export class ProjectPageComponent implements OnInit {
  readonly project = signal<Project | null>(null);
  readonly role = signal('REVIEWER');
  readonly videos = signal<VideoItem[]>([]);
  readonly summary = signal<ReviewSummary | null>(null);
  readonly tab = signal<'videos' | 'team' | 'audit' | 'settings'>('videos');
  readonly members = signal<any[]>([]);
  readonly invitations = signal<any[]>([]);
  readonly auditEntries = signal<any[]>([]);

  newVideoTitle = '';
  inviteEmail = '';
  inviteRole = 'REVIEWER';

  editName = '';
  editClient = '';
  editDescription = '';
  editDueDate = '';

  constructor(
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly api: ApiService,
    private readonly toasts: ToastService
  ) {}

  async ngOnInit(): Promise<void> {
    this.route.paramMap.subscribe(async params => {
      const id = params.get('id');
      if (id) await this.load(id);
    });
  }

  async load(id: string): Promise<void> {
    try {
      const access = await this.api.getProjectAccess(id);
      this.project.set(access.project);
      this.role.set(access.role);
      this.editName = access.project.name;
      this.editClient = access.project.client || '';
      this.editDescription = access.project.description || '';
      this.editDueDate = access.project.dueDate || '';

      const [vids, sum] = await Promise.all([
        this.api.getProjectVideos(id),
        this.api.getProjectReviewSummary(id).catch(() => null)
      ]);
      this.videos.set(vids);
      this.summary.set(sum);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo cargar el proyecto', 'error');
    }
  }

  canEdit(): boolean {
    return this.role() === 'OWNER' || this.role() === 'EDITOR';
  }

  isProjectEditable(status: string): boolean {
    return status !== 'APPROVED' && status !== 'ARCHIVED';
  }

  availableTransitions(status: string): string[] {
    const map: Record<string, string[]> = {
      DRAFT: ['EDITING'],
      EDITING: ['IN_REVIEW'],
      IN_REVIEW: ['CHANGES_REQUESTED', 'APPROVED'],
      CHANGES_REQUESTED: ['EDITING', 'IN_REVIEW'],
      APPROVED: ['EDITING', 'ARCHIVED'],
      ARCHIVED: ['EDITING']
    };
    return map[status] || [];
  }

  videoSummary(videoId: string) {
    return this.summary()?.videos?.find(v => v.videoId === videoId) || null;
  }

  async changeStatus(next: string): Promise<void> {
    const p = this.project();
    if (!p) return;
    try {
      const updated = await this.api.changeProjectStatus(p.id, next);
      this.project.set(updated);
      this.toasts.show('Estado actualizado a ' + next, 'success');
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo cambiar el estado', 'error');
    }
  }

  async createVideo(): Promise<void> {
    const p = this.project();
    if (!p || !this.newVideoTitle.trim()) return;
    try {
      const created = await this.api.createVideo(p.id, this.newVideoTitle.trim());
      this.newVideoTitle = '';
      this.toasts.show('Video creado. Sube su primera versión.', 'success');
      await this.router.navigate(['/videos', created.id]);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'Error al crear video', 'error');
    }
  }

  async loadTeam(): Promise<void> {
    this.tab.set('team');
    const p = this.project();
    if (!p) return;
    const data = await this.api.getProjectMembers(p.id);
    this.members.set(data.members || []);
    this.invitations.set(data.invitations || []);
  }

  async invite(): Promise<void> {
    const p = this.project();
    if (!p || !this.inviteEmail.trim()) return;
    try {
      const res = await this.api.inviteMember(p.id, this.inviteEmail.trim(), this.inviteRole);
      this.inviteEmail = '';
      this.toasts.show(res.message, 'success');
      await this.loadTeam();
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo invitar', 'error');
    }
  }

  async revoke(accountId: string): Promise<void> {
    const p = this.project();
    if (!p) return;
    await this.api.revokeMember(p.id, accountId);
    await this.loadTeam();
  }

  async cancelInvite(invId: string): Promise<void> {
    const p = this.project();
    if (!p) return;
    await this.api.revokeInvitation(p.id, invId);
    await this.loadTeam();
  }

  async loadAudit(): Promise<void> {
    this.tab.set('audit');
    const p = this.project();
    if (!p) return;
    try {
      this.auditEntries.set(await this.api.getProjectAudit(p.id));
    } catch {
      this.auditEntries.set([]);
    }
  }

  async saveDetails(): Promise<void> {
    const p = this.project();
    if (!p) return;
    try {
      const updated = await this.api.updateProject(p.id, {
        name: this.editName.trim(),
        client: this.editClient.trim() || undefined,
        description: this.editDescription.trim() || undefined,
        dueDate: this.editDueDate || null
      });
      this.project.set(updated);
      this.toasts.show('Proyecto actualizado.', 'success');
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo guardar', 'error');
    }
  }

  async removeProject(): Promise<void> {
    const p = this.project();
    if (!p || !confirm('¿Eliminar este proyecto y todos sus videos?')) return;
    await this.api.deleteProject(p.id);
    this.toasts.show('Proyecto eliminado.', 'info');
    await this.router.navigateByUrl('/');
  }
}
