import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AdBannerComponent } from '../components/ad-banner.component';
import { ApiService } from '../core/api.service';
import { AssistantRecommendation, ProjectCard, WorkspaceAccess, WorkspaceUsage } from '../core/models';
import { ToastService } from '../core/toast.service';

@Component({
  selector: 'fn-dashboard-page',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, AdBannerComponent],
  template: `
    <div class="page-header">
      <div>
        <div class="eyebrow">Panel Principal</div>
        <h1>Proyectos de Revisión Audiovisual</h1>
        <p>Gestiona entregas de video, revisiones cuadro por cuadro y recomendaciones con IA local.</p>
      </div>
      <div class="actions-row">
        <a class="btn" routerLink="/assistant">Asistente IA</a>
        @if (ownerWorkspace()) {
          <button class="btn primary" type="button" (click)="showNewModal.set(!showNewModal())">
            + Nuevo proyecto
          </button>
        }
      </div>
    </div>

    <fn-ad-banner [workspaceId]="ownerWorkspace()?.id"></fn-ad-banner>

    <div class="grid-4" style="margin-bottom: 18px;">
      <div class="kpi-card">
        <div class="label">Proyectos activos</div>
        <div class="value">{{ activeCount() }}</div>
      </div>
      <div class="kpi-card">
        <div class="label">En revisión</div>
        <div class="value">{{ inReviewCount() }}</div>
      </div>
      <div class="kpi-card">
        <div class="label">Cambios solicitados</div>
        <div class="value">{{ changesCount() }}</div>
      </div>
      <div class="kpi-card">
        <div class="label">Vencidos</div>
        <div class="value" [style.color]="overdueCount() > 0 ? 'var(--danger)' : 'inherit'">{{ overdueCount() }}</div>
      </div>
    </div>

    @if (usage(); as u) {
      <div class="card" style="margin-bottom: 18px;">
        <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; flex-wrap: wrap; gap: 8px;">
          <div>
            <strong>Espacio: {{ ownerWorkspace()?.name }}</strong>
            <span class="badge primary" style="margin-left: 8px;">Plan {{ u.planName }}</span>
          </div>
          <div class="actions-row">
            <span class="muted">{{ formatBytes(u.usedBytes) }} / {{ formatBytes(u.maxBytes) }} usados</span>
            <a class="btn sm" routerLink="/billing">{{ u.plan === 'FREE' ? 'Mejorar a Pro (Sin anuncios)' : 'Administrar plan' }}</a>
          </div>
        </div>
        <div class="progress-track">
          <div class="progress-fill" [style.width.%]="usagePercent(u)"></div>
        </div>
      </div>
    }

    @if (aiRecs().length > 0) {
      <div class="card" style="margin-bottom: 18px; border-color: rgba(124,108,255,0.45);">
        <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px;">
          <div>
            <span class="badge primary">Asistente IA · Recomendación de prioridad</span>
            <span class="muted" style="margin-left: 8px; font-size: 12px;">{{ aiSummary() }}</span>
          </div>
          <a class="btn sm" routerLink="/assistant">Ver todo</a>
        </div>
        <div class="grid-3">
          @for (rec of aiRecs().slice(0, 3); track rec.projectId) {
            <div class="card" style="padding: 12px; background: #111522;">
              <div style="display: flex; justify-content: space-between; align-items: center;">
                <strong>{{ rec.projectName }}</strong>
                <span class="badge" [class.danger]="rec.priorityLevel === 'ALTA'" [class.warning]="rec.priorityLevel === 'MEDIA'">
                  Prioridad {{ rec.priorityLevel }}
                </span>
              </div>
              <div class="muted" style="font-size: 12px; margin: 6px 0 10px;">{{ rec.reasons.join(' · ') }}</div>
              <a class="btn sm primary" [routerLink]="rec.deepLink">Ir ahora →</a>
            </div>
          }
        </div>
      </div>
    }

    @if (showNewModal()) {
      <div class="card" style="margin-bottom: 18px; border-color: var(--primary);">
        <h3 style="margin-top: 0;">Crear nuevo proyecto</h3>
        <form (ngSubmit)="createProject()">
          <div class="grid-2">
            <div class="field">
              <label>Nombre del proyecto *</label>
              <input class="input" name="name" [(ngModel)]="newName" required placeholder="Ej. Spot Campaña Navidad">
            </div>
            <div class="field">
              <label>Cliente</label>
              <input class="input" name="client" [(ngModel)]="newClient" placeholder="Ej. Corporación Favorita">
            </div>
          </div>
          <div class="grid-2">
            <div class="field">
              <label>Fecha de entrega</label>
              <input class="input" type="date" name="dueDate" [(ngModel)]="newDueDate">
            </div>
            <div class="field">
              <label>Descripción</label>
              <input class="input" name="description" [(ngModel)]="newDescription" placeholder="Objetivo y entregables del proyecto">
            </div>
          </div>
          <div class="actions-row">
            <button class="btn primary" type="submit">Crear proyecto</button>
            <button class="btn" type="button" (click)="showNewModal.set(false)">Cancelar</button>
          </div>
        </form>
      </div>
    }

    <div class="actions-row" style="margin-bottom: 14px;">
      <input class="input" style="max-width: 300px;" [(ngModel)]="search" placeholder="Buscar por nombre o cliente...">
      <select class="select" style="max-width: 210px;" [(ngModel)]="statusFilter">
        <option value="ALL">Todos los estados</option>
        <option value="DRAFT">Borrador</option>
        <option value="EDITING">En edición</option>
        <option value="IN_REVIEW">En revisión</option>
        <option value="CHANGES_REQUESTED">Cambios solicitados</option>
        <option value="APPROVED">Aprobado</option>
        <option value="ARCHIVED">Archivado</option>
      </select>
    </div>

    @if (filteredProjects().length === 0) {
      <div class="card" style="text-align: center; padding: 36px;">
        <h3>No hay proyectos que coincidan</h3>
        <p class="muted">Crea tu primer proyecto audiovisual para subir videos en MP4, WebM, MOV, MKV o AVI.</p>
      </div>
    } @else {
      <div class="grid-3">
        @for (card of filteredProjects(); track card.project.id) {
          <a class="card" style="display: block; color: inherit;" [routerLink]="['/projects', card.project.id]">
            <div style="display: flex; justify-content: space-between; gap: 8px; margin-bottom: 8px;">
              <span class="badge" [class.success]="card.project.status === 'APPROVED'"
                    [class.warning]="card.project.status === 'IN_REVIEW' || card.project.status === 'CHANGES_REQUESTED'">
                {{ statusLabel(card.project.status) }}
              </span>
              @if (card.overdue) {
                <span class="badge danger">Vencido</span>
              }
            </div>
            <h3 style="margin: 4px 0;">{{ card.project.name }}</h3>
            @if (card.project.client) {
              <div class="muted" style="font-size: 12px;">Cliente: {{ card.project.client }}</div>
            }
            @if (card.project.description) {
              <p class="muted" style="font-size: 13px; margin: 8px 0;">{{ card.project.description }}</p>
            }
            <div style="display: flex; justify-content: space-between; margin-top: 12px; font-size: 12px;" class="muted">
              <span>Rol: {{ card.role }}</span>
              <span>{{ card.project.dueDate ? ('Entrega: ' + card.project.dueDate) : card.workspaceName }}</span>
            </div>
          </a>
        }
      </div>
    }
  `
})
export class DashboardPageComponent implements OnInit {
  readonly projects = signal<ProjectCard[]>([]);
  readonly workspaces = signal<WorkspaceAccess[]>([]);
  readonly usage = signal<WorkspaceUsage | null>(null);
  readonly aiRecs = signal<AssistantRecommendation[]>([]);
  readonly aiSummary = signal('');
  readonly showNewModal = signal(false);

  search = '';
  statusFilter = 'ALL';

  newName = '';
  newClient = '';
  newDescription = '';
  newDueDate = '';

  readonly ownerWorkspace = computed<WorkspaceAccess | null>(() => this.workspaces().find(w => w.role === 'OWNER') || this.workspaces()[0] || null);
  readonly activeCount = computed(() => this.projects().filter(p => p.project.status !== 'ARCHIVED').length);
  readonly inReviewCount = computed(() => this.projects().filter(p => p.project.status === 'IN_REVIEW').length);
  readonly changesCount = computed(() => this.projects().filter(p => p.project.status === 'CHANGES_REQUESTED').length);
  readonly overdueCount = computed(() => this.projects().filter(p => p.overdue).length);

  constructor(
    private readonly api: ApiService,
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly toasts: ToastService
  ) {}

  async ngOnInit(): Promise<void> {
    const inv = this.route.snapshot.queryParamMap.get('invite') || sessionStorage.getItem('fn_pending_invite');
    if (inv) {
      sessionStorage.removeItem('fn_pending_invite');
      try {
        const joined = await this.api.acceptInvitation(inv);
        this.toasts.show('Te uniste al proyecto.', 'success');
        await this.router.navigate(['/projects', joined.project.id]);
        return;
      } catch (e: any) {
        this.toasts.show(e?.error?.error || 'No se pudo aceptar la invitación', 'error');
      }
    }
    await this.reload();
  }

  async reload(): Promise<void> {
    try {
      const [cards, spaces] = await Promise.all([this.api.getDashboardProjects(), this.api.getWorkspaces()]);
      this.projects.set(cards);
      this.workspaces.set(spaces);
      const own = spaces.find(w => w.role === 'OWNER');
      if (own) {
        this.api.getWorkspaceUsage(own.id).then(u => this.usage.set(u)).catch(() => {});
      }
      this.api.getAssistantRecommendations().then(res => {
        this.aiRecs.set(res.recommendations || []);
        this.aiSummary.set(res.summary || '');
      }).catch(() => {});
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'Error al cargar el panel', 'error');
    }
  }

  filteredProjects(): ProjectCard[] {
    const q = this.search.trim().toLowerCase();
    return this.projects().filter(c => {
      const matchState = this.statusFilter === 'ALL' || c.project.status === this.statusFilter;
      const matchText = !q
        || c.project.name.toLowerCase().includes(q)
        || (c.project.client || '').toLowerCase().includes(q);
      return matchState && matchText;
    });
  }

  async createProject(): Promise<void> {
    const ws = this.ownerWorkspace();
    if (!ws || !this.newName.trim()) return;
    try {
      const created = await this.api.createProject(ws.id, {
        name: this.newName.trim(),
        client: this.newClient.trim() || undefined,
        description: this.newDescription.trim() || undefined,
        dueDate: this.newDueDate || null
      });
      this.toasts.show('Proyecto creado.', 'success');
      await this.router.navigate(['/projects', created.id]);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo crear el proyecto', 'error');
    }
  }

  usagePercent(u: WorkspaceUsage): number {
    return u.maxBytes > 0 ? Math.min(100, Math.round((u.usedBytes / u.maxBytes) * 100)) : 0;
  }

  formatBytes(bytes: number): string {
    if (bytes >= 1073741824) return (bytes / 1073741824).toFixed(2) + ' GB';
    return (bytes / 1048576).toFixed(1) + ' MB';
  }

  statusLabel(status: string): string {
    const map: Record<string, string> = {
      DRAFT: 'Borrador',
      EDITING: 'En edición',
      IN_REVIEW: 'En revisión',
      CHANGES_REQUESTED: 'Cambios solicitados',
      APPROVED: 'Aprobado',
      ARCHIVED: 'Archivado'
    };
    return map[status] || status;
  }
}
