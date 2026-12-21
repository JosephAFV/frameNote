import { CommonModule } from '@angular/common';
import { Component, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { AssistantRecommendation } from '../core/models';
import { ToastService } from '../core/toast.service';

@Component({
  selector: 'fn-assistant-page',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="page-header">
      <div>
        <div class="eyebrow">Python 3.12 · FastAPI · SQLite · OpenAI GPT-4o-mini</div>
        <h1>Asistente Inteligente de Recomendación de Videos</h1>
        <p>{{ summary() }}</p>
      </div>
      <div class="actions-row">
        <span class="badge" [class.success]="llmConnected()" [class.warning]="!llmConnected()">
          {{ llmConnected() ? ('OpenAI Activo · ' + modelName()) : ('Modo Respaldo Local · ' + modelName()) }}
        </span>
      </div>
    </div>

    <div class="grid-2" style="margin-bottom: 18px;">
      <div class="card">
        <h3 style="margin-top: 0;">Consultar al Asistente IA</h3>
        <p class="muted" style="font-size: 13px;">
          Pide recomendaciones de títulos, descripciones, formatos de exportación o prioridad de entregas.
        </p>
        <form (ngSubmit)="ask()">
          <div class="field">
            <textarea class="textarea" name="q" [(ngModel)]="question" required
                      placeholder="Ej. ¿Qué video debería revisar primero hoy y qué formato recomiendas para entrega comercial?"></textarea>
          </div>
          <button class="btn primary" type="submit" [disabled]="busy()">
            {{ busy() ? 'Generando respuesta...' : 'Consultar Asistente' }}
          </button>
        </form>
        @if (answer()) {
          <div style="margin-top: 14px; padding: 12px; border-radius: 10px; background: #101420; border: 1px solid var(--border);">
            <div class="badge primary" style="margin-bottom: 6px;">{{ answerEngine() }}</div>
            <div>{{ answer() }}</div>
          </div>
        }
      </div>

      <div class="card">
        <h3 style="margin-top: 0;">Historial reciente en SQLite ({{ history().length }})</h3>
        @if (history().length === 0) {
          <p class="muted">Aún no hay análisis guardados. Abre cualquier video en la Sala de Revisión y pulsa «Analizar con IA Local».</p>
        }
        @for (h of history().slice(0, 5); track h.id) {
          <div style="padding: 8px 0; border-bottom: 1px solid var(--border); font-size: 13px;">
            <div style="display: flex; justify-content: space-between;">
              <span class="badge">{{ h.targetType }}</span>
              <span class="muted">{{ h.createdAt | date:'short' }}</span>
            </div>
            <div style="margin-top: 4px;">
              @if (h.analysis?.suggestedTitles) {
                <strong>{{ h.analysis.suggestedTitles[0] }}</strong>
              } @else if (h.analysis?.question) {
                <strong>{{ h.analysis.question }}</strong>
              }
            </div>
          </div>
        }
      </div>
    </div>

    <h3>Cola priorizada de videos y proyectos por revisar</h3>
    @if (recommendations().length === 0) {
      <div class="card"><p class="muted">No tienes proyectos pendientes de revisión.</p></div>
    } @else {
      <div class="grid-3">
        @for (rec of recommendations(); track rec.projectId) {
          <div class="card">
            <div style="display: flex; justify-content: space-between; margin-bottom: 8px;">
              <span class="badge" [class.danger]="rec.priorityLevel === 'ALTA'" [class.warning]="rec.priorityLevel === 'MEDIA'">
                Prioridad {{ rec.priorityLevel }} ({{ rec.priorityScore }}/100)
              </span>
              <span class="badge">{{ rec.status }}</span>
            </div>
            <h3 style="margin: 4px 0;">{{ rec.projectName }}</h3>
            <ul class="muted" style="padding-left: 18px; font-size: 12px; margin: 8px 0 14px;">
              @for (r of rec.reasons; track r) {
                <li>{{ r }}</li>
              }
            </ul>
            <a class="btn primary sm" [routerLink]="rec.deepLink">Abrir entrega recomendada →</a>
          </div>
        }
      </div>
    }
  `
})
export class AssistantPageComponent implements OnInit {
  readonly summary = signal('Analizando tus proyectos y versiones de video...');
  readonly llmConnected = signal(false);
  readonly modelName = signal('gpt-4o-mini-2024-07-18');
  readonly recommendations = signal<AssistantRecommendation[]>([]);
  readonly history = signal<any[]>([]);
  readonly busy = signal(false);

  question = '';
  readonly answer = signal('');
  readonly answerEngine = signal('');

  constructor(private readonly api: ApiService, private readonly toasts: ToastService) {}

  async ngOnInit(): Promise<void> {
    await this.reload();
  }

  async reload(): Promise<void> {
    try {
      const [recRes, hist] = await Promise.all([
        this.api.getAssistantRecommendations(),
        this.api.getAssistantHistory()
      ]);
      this.summary.set(recRes.summary);
      this.llmConnected.set(recRes.llmConnected);
      this.modelName.set(recRes.configuredModel);
      this.recommendations.set(recRes.recommendations || []);
      this.history.set(hist || []);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo cargar el asistente IA', 'error');
    }
  }

  async ask(): Promise<void> {
    if (!this.question.trim()) return;
    this.busy.set(true);
    try {
      const res = await this.api.askAssistant(this.question.trim());
      this.answer.set(res.answer);
      this.answerEngine.set(res.engine);
      this.question = '';
      this.history.set(await this.api.getAssistantHistory());
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'Error en consulta IA', 'error');
    } finally {
      this.busy.set(false);
    }
  }
}
