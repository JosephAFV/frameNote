import { CommonModule } from '@angular/common';
import { Component, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { SupportedFormat, VideoItem, VideoVersion } from '../core/models';
import { ToastService } from '../core/toast.service';

@Component({
  selector: 'fn-video-versions-page',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    @if (video(); as v) {
      <div class="page-header">
        <div>
          <div class="eyebrow"><a [routerLink]="['/projects', v.projectId]">← Volver al proyecto</a></div>
          <h1>{{ v.title }} · Historial de Versiones</h1>
          <p>Soporte multi-formato validado por cabeceras binarias y FFmpeg:</p>
          <div class="actions-row" style="margin-top: 8px;">
            @for (fmt of formats(); track fmt.code) {
              <span class="badge info" [title]="fmt.description">{{ fmt.code }} ({{ fmt.extension }})</span>
            }
          </div>
        </div>
        @if (versions().length > 0) {
          <a class="btn primary" [routerLink]="['/versions', versions()[0].id]">▶ Abrir última versión en Sala de Revisión</a>
        }
      </div>

      <div class="card" style="margin-bottom: 18px;">
        <h3 style="margin-top: 0;">Publicar nueva versión de video</h3>
        <div class="field">
          <label>Archivo de video (MP4, WebM, MOV, MKV, AVI)</label>
          <input class="input" type="file" accept=".mp4,.webm,.mov,.mkv,.avi,video/*" (change)="onFileSelected($event)">
        </div>
        <div class="field">
          <label>Notas de cambio (¿Qué se ajustó respecto a la versión anterior?)</label>
          <textarea class="textarea" [(ngModel)]="changeNotes" placeholder="Ej. Corrección de niveles de locución, etalonaje de escena 2 y nuevo cierre."></textarea>
        </div>

        @if (uploading()) {
          <div style="margin-bottom: 12px;">
            <div style="display: flex; justify-content: space-between; font-size: 12px; margin-bottom: 4px;">
              <span>Subiendo y procesando contenedor con FFmpeg...</span>
              <strong>{{ progress() }}%</strong>
            </div>
            <div class="progress-track">
              <div class="progress-fill" [style.width.%]="progress()"></div>
            </div>
          </div>
        }

        <button class="btn primary" type="button" [disabled]="!selectedFile || uploading()" (click)="upload()">
          {{ uploading() ? 'Subiendo...' : 'Subir versión' }}
        </button>
      </div>

      <div class="grid-2">
        @for (ver of versions(); track ver.id) {
          <div class="card">
            <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px;">
              <div class="actions-row">
                <strong style="font-size: 16px;">Versión {{ ver.version }}</strong>
                <span class="badge primary">{{ ver.originalFormat || 'MP4' }}</span>
                @if (ver.videoCodec) {
                  <span class="badge">{{ ver.videoCodec }}</span>
                }
                @if (ver.width && ver.height) {
                  <span class="badge success">{{ ver.width }}×{{ ver.height }}</span>
                }
              </div>
              <span class="muted" style="font-size: 12px;">{{ ver.createdAt | date:'short' }}</span>
            </div>

            <div class="muted" style="font-size: 12px; margin-bottom: 8px;">
              Duración: {{ formatDuration(ver.durationMs) }} · Tamaño: {{ (ver.sizeBytes / 1048576).toFixed(2) }} MB
            </div>

            @if (ver.changeNotes) {
              <p style="background: #101420; padding: 10px; border-radius: 8px; margin: 8px 0;">
                {{ ver.changeNotes }}
              </p>
            }

            <div class="actions-row" style="margin-top: 12px;">
              <a class="btn primary sm" [routerLink]="['/versions', ver.id]">▶ Revisar / Comentar</a>
            </div>
          </div>
        }
      </div>
    }
  `
})
export class VideoVersionsPageComponent implements OnInit {
  readonly video = signal<VideoItem | null>(null);
  readonly versions = signal<VideoVersion[]>([]);
  readonly formats = signal<SupportedFormat[]>([]);
  readonly uploading = signal(false);
  readonly progress = signal(0);

  selectedFile: File | null = null;
  probedClientDurationMs: number | null = null;
  changeNotes = '';

  constructor(
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly api: ApiService,
    private readonly toasts: ToastService
  ) {}

  async ngOnInit(): Promise<void> {
    this.api.getSupportedFormats().then(f => this.formats.set(f)).catch(() => {});
    const id = this.route.snapshot.paramMap.get('id');
    if (id) await this.load(id);
  }

  async load(videoId: string): Promise<void> {
    try {
      const [v, list] = await Promise.all([this.api.getVideo(videoId), this.api.getVideoVersions(videoId)]);
      this.video.set(v);
      this.versions.set(list);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'Error al cargar versiones', 'error');
    }
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] || null;
    this.selectedFile = file;
    this.probedClientDurationMs = null;
    if (!file) return;

    // Intenta leer duración desde HTML5 Video en el navegador como respaldo para contenedores sin cabecera mvhd
    const tempVideo = document.createElement('video');
    tempVideo.preload = 'metadata';
    const objectUrl = URL.createObjectURL(file);
    tempVideo.onloadedmetadata = () => {
      if (Number.isFinite(tempVideo.duration) && tempVideo.duration > 0) {
        this.probedClientDurationMs = Math.round(tempVideo.duration * 1000);
      }
      URL.revokeObjectURL(objectUrl);
    };
    tempVideo.onerror = () => URL.revokeObjectURL(objectUrl);
    tempVideo.src = objectUrl;
  }

  async upload(): Promise<void> {
    const v = this.video();
    if (!v || !this.selectedFile) return;
    this.uploading.set(true);
    this.progress.set(0);
    try {
      const created = await this.api.uploadVersion(
        v.id,
        this.selectedFile,
        this.changeNotes,
        this.probedClientDurationMs || 15000,
        pct => this.progress.set(pct)
      );
      this.toasts.show(`Versión ${created.version} (${created.originalFormat}) publicada.`, 'success');
      await this.router.navigate(['/versions', created.id]);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo subir el archivo de video', 'error');
    } finally {
      this.uploading.set(false);
    }
  }

  formatDuration(ms: number): string {
    const sec = Math.max(0, Math.round((ms || 0) / 1000));
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${m}:${s.toString().padStart(2, '0')}`;
  }
}
