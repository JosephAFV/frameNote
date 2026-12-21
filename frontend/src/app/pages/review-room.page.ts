import { CommonModule } from '@angular/common';
import { Component, ElementRef, OnDestroy, OnInit, ViewChild, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import {
  AdDecision,
  AnnotationView,
  CommentView,
  VideoAiAnalysis,
  VideoItem,
  VideoVersion
} from '../core/models';
import { ToastService } from '../core/toast.service';

declare global {
  interface Window {
    google?: any;
  }
}

@Component({
  selector: 'fn-review-room-page',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    @if (version(); as ver) {
      <div class="page-header">
        <div>
          <div class="eyebrow">
            @if (video(); as vid) {
              <a [routerLink]="['/projects', vid.projectId]">← Proyecto</a> ·
              <a [routerLink]="['/videos', vid.id]">{{ vid.title }}</a>
            }
          </div>
          <h1>
            Sala de Revisión · v{{ ver.version }}
            <span class="badge primary" style="margin-left: 8px;">{{ ver.originalFormat || 'MP4' }}</span>
            @if (ver.width && ver.height) {
              <span class="badge success" style="margin-left: 6px;">{{ ver.width }}×{{ ver.height }}</span>
            }
          </h1>
          @if (ver.changeNotes) {
            <p>Notas de versión: {{ ver.changeNotes }}</p>
          }
        </div>
        <div class="actions-row">
          @if (allVersions().length > 1) {
            <select class="select" style="width: auto;" [ngModel]="ver.id" (ngModelChange)="switchVersion($event)">
              @for (item of allVersions(); track item.id) {
                <option [value]="item.id">Versión {{ item.version }} ({{ item.originalFormat || 'MP4' }})</option>
              }
            </select>
          }
          <button class="btn sm" type="button" (click)="downloadVideoAndSuggest()">
            ⬇ Descargar video
          </button>
          <button class="btn primary sm" type="button" (click)="sideTab.set('ai'); runAiAnalysis()">
            ✨ Recomendación IA
          </button>
        </div>
      </div>

      @if (prerollDecision()?.showAd && !prerollHandledForVersion) {
        <div class="ad-banner" style="padding: 10px 14px; margin-bottom: 12px;">
          <span style="font-size: 13px;">
            <span class="badge warning" style="margin-right: 6px;">Plan Free</span>
            Esta cuenta incluye anuncios breves para financiar el almacenamiento gratuito.
          </span>
          <a class="btn sm primary" routerLink="/billing">Quitar anuncios con Pro</a>
        </div>
      }

      @if (openAnnotationsCount() === 0 && annotations().length > 0) {
        <div class="card" style="margin-bottom: 12px; border-color: rgba(16,185,129,0.45); display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap;">
          <div>
            <span class="badge success" style="margin-right: 8px;">✓ Revisiones completadas</span>
            <strong>Todas las observaciones están resueltas.</strong> Tu video está listo para descargar y publicar con sugerencias de IA.
          </div>
          <div class="actions-row">
            <button class="btn primary sm" type="button" (click)="downloadVideoAndSuggest()">⬇ Descargar y ver paquete IA</button>
          </div>
        </div>
      }

      <div class="review-layout">
        <!-- Columna izquierda: Reproductor + Google IMA SDK + Canvas de dibujo + Línea de tiempo -->
        <div>
          <div class="stage-box">
            <video #videoEl
                   [src]="streamUrl()"
                   controls
                   playsinline
                   (timeupdate)="onTimeUpdate()"
                   (play)="onVideoPlayAttempt()">
            </video>

            <canvas #canvasEl
                    class="draw-canvas"
                    [class.drawing]="drawingMode()"
                    width="960"
                    height="540"
                    (pointerdown)="startStroke($event)"
                    (pointermove)="moveStroke($event)"
                    (pointerup)="endStroke()">
            </canvas>

            <!-- Contenedor oficial de Google IMA SDK -->
            <div #imaContainer class="ima-sdk-slot" [style.display]="imaSdkActive() ? 'block' : 'none'"></div>

            <!-- Respaldo VAST / Pre-Roll si el navegador bloquea DoubleClick o está sin internet -->
            @if (fallbackAdActive() && prerollDecision()?.fallbackCreative; as ad) {
              <div class="ima-ad-overlay">
                <div style="display: flex; justify-content: space-between; align-items: center;">
                  <span class="badge warning">Anuncio Pre-Roll · Plan Free ({{ ad.sponsor }})</span>
                  <a class="btn sm" routerLink="/billing">Pasar a Pro (Sin anuncios)</a>
                </div>
                <div style="max-width: 520px; margin: auto; text-align: center;">
                  <h2 style="margin: 0 0 8px;">{{ ad.title }}</h2>
                  <p class="muted" style="margin: 0 0 16px;">{{ ad.headline }}</p>
                  <button class="btn primary" type="button" (click)="clickPrerollFallback(ad.targetUrl, ad.id)">
                    {{ ad.ctaText }} ↗
                  </button>
                </div>
                <div style="display: flex; justify-content: flex-end;">
                  <button class="btn" type="button" [disabled]="skipCountdown() > 0" (click)="skipPrerollFallback(ad.id)">
                    {{ skipCountdown() > 0 ? ('Omitir anuncio en ' + skipCountdown() + ' s') : 'Omitir anuncio ▶|' }}
                  </button>
                </div>
              </div>
            }
          </div>

          <!-- Controles cuadro por cuadro y herramientas de trazo -->
          <div class="card" style="margin-top: 12px;">
            <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 10px;">
              <div class="actions-row">
                <button class="btn sm" type="button" (click)="stepFrame(-1)">◀ -1 cuadro</button>
                <button class="btn sm" type="button" (click)="stepFrame(1)">+1 cuadro ▶</button>
                <span class="badge mono">{{ formatMs(currentTimeMs()) }} / {{ formatMs(ver.durationMs) }}</span>
              </div>

              <div class="actions-row">
                <button class="btn sm" [class.primary]="drawingMode()" type="button" (click)="toggleDrawing()">
                  ✏ {{ drawingMode() ? 'Dibujando en fotograma' : 'Dibujar en fotograma' }}
                </button>
                @if (drawingMode()) {
                  @for (c of palette; track c) {
                    <button type="button"
                            (click)="strokeColor = c"
                            [style.background]="c"
                            [style.outline]="strokeColor === c ? '2px solid #fff' : 'none'"
                            style="width: 22px; height: 22px; border-radius: 50%; border: none; cursor: pointer;">
                    </button>
                  }
                  <button class="btn sm" type="button" (click)="clearDraftDrawing()">Limpiar trazo</button>
                }
              </div>
            </div>

            <!-- Marcadores de observaciones en la línea de tiempo -->
            <div style="position: relative; height: 18px; background: #0e121b; border-radius: 99px; margin-top: 12px; border: 1px solid var(--border);">
              @for (n of annotations(); track n.id) {
                <button type="button"
                        [title]="formatMs(n.timestampMs) + ' · ' + (n.text || 'Dibujo')"
                        (click)="selectAnnotation(n)"
                        [style.left.%]="ver.durationMs > 0 ? (n.timestampMs / ver.durationMs) * 100 : 0"
                        [style.background]="n.status === 'RESOLVED' ? 'var(--success)' : 'var(--primary)'"
                        style="position: absolute; top: 2px; width: 12px; height: 12px; border-radius: 50%; border: 2px solid #fff; transform: translateX(-50%); cursor: pointer; padding: 0;">
                </button>
              }
            </div>

            <!-- Formulario para registrar observación en el instante exacto -->
            <form style="margin-top: 14px; display: flex; gap: 8px;" (ngSubmit)="submitAnnotation()">
              <input class="input" name="noteText" [(ngModel)]="newNoteText"
                     [placeholder]="'Dejar observación en ' + formatMs(currentTimeMs()) + (draftPaths.length ? ' (con ' + draftPaths.length + ' trazos)' : '') + '...'">
              <button class="btn primary" type="submit">Guardar nota</button>
            </form>
          </div>
        </div>

        <!-- Columna derecha: Observaciones / Hilos + Asistente IA Local -->
        <div class="card">
          <div class="tabs">
            <button class="tab-btn" [class.active]="sideTab() === 'notes'" (click)="sideTab.set('notes')">
              Observaciones ({{ annotations().length }})
            </button>
            <button class="tab-btn" [class.active]="sideTab() === 'ai'" (click)="sideTab.set('ai')">
              ✨ Paquete IA (GPT-4o)
            </button>
          </div>

          @if (sideTab() === 'notes') {
            @if (annotations().length === 0) {
              <p class="muted">No hay observaciones en esta versión. Pausa el video, dibuja sobre el cuadro o escribe un comentario.</p>
            }
            @for (n of annotations(); track n.id) {
              <div class="card" style="padding: 12px; background: #111522; cursor: pointer;"
                   [style.border-color]="selectedNote()?.id === n.id ? 'var(--primary)' : 'var(--border)'"
                   (click)="selectAnnotation(n)">
                <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 4px;">
                  <div class="actions-row">
                    <span class="badge primary mono">{{ formatMs(n.timestampMs) }}</span>
                    <strong>{{ n.authorName }}</strong>
                    @if (n.geometryJson) { <span class="badge info">🎨 Trazo</span> }
                  </div>
                  <span class="badge" [class.success]="n.status === 'RESOLVED'" [class.warning]="n.status !== 'RESOLVED'">
                    {{ n.status }}
                  </span>
                </div>

                @if (n.text) {
                  <div style="margin: 6px 0;">{{ n.text }}</div>
                }

                <div class="actions-row" style="margin-top: 8px;">
                  @if (n.status !== 'RESOLVED') {
                    <button class="btn sm" type="button" (click)="updateNoteStatus(n, 'IN_PROGRESS', $event)">En curso</button>
                    <button class="btn sm primary" type="button" (click)="updateNoteStatus(n, 'RESOLVED', $event)">Resolver ✓</button>
                  } @else {
                    <button class="btn sm" type="button" (click)="updateNoteStatus(n, 'REOPENED', $event)">Reabrir</button>
                  }
                  <button class="btn sm danger" type="button" (click)="removeNote(n, $event)">Borrar</button>
                </div>

                @if (selectedNote()?.id === n.id) {
                  <div style="margin-top: 10px; padding-top: 10px; border-top: 1px solid var(--border);" (click)="$event.stopPropagation()">
                    @for (c of comments(); track c.id) {
                      <div style="font-size: 12px; margin-bottom: 6px;">
                        <strong>{{ c.authorName }}:</strong> {{ c.text }}
                      </div>
                    }
                    <form style="display: flex; gap: 6px; margin-top: 6px;" (ngSubmit)="submitComment(n.id)">
                      <input class="input" style="padding: 6px 10px; font-size: 12px;" name="reply" [(ngModel)]="replyText" placeholder="Responder en hilo...">
                      <button class="btn sm primary" type="submit">Enviar</button>
                    </form>
                  </div>
                }
              </div>
            }
          }

          @if (sideTab() === 'ai') {
            <div style="margin-bottom: 14px;">
              <button class="btn primary block" type="button" [disabled]="aiLoading()" (click)="runAiAnalysis()">
                {{ aiLoading() ? 'Generando recomendaciones con GPT-4o-mini...' : 'Regenerar títulos, descripción y mejoras' }}
              </button>
            </div>

            @if (aiAnalysis(); as ai) {
              <div class="actions-row" style="margin-bottom: 10px;">
                <span class="badge primary">Motor: {{ ai.engine }}</span>
                @if (ai.readyForRelease) {
                  <span class="badge success">Listo para publicar</span>
                }
              </div>

              <h4 style="margin: 10px 0 6px;">Títulos recomendados</h4>
              <div style="display: flex; flex-direction: column; gap: 6px; margin-bottom: 12px;">
                @for (t of ai.suggestedTitles; track t) {
                  <div style="display: flex; justify-content: space-between; align-items: center; gap: 8px; background: #101420; padding: 8px 10px; border-radius: 8px;">
                    <span style="font-size: 13px;">{{ t }}</span>
                    <button class="btn sm" type="button" (click)="copyText(t, 'Título copiado')">Copiar</button>
                  </div>
                }
              </div>

              <div style="display: flex; justify-content: space-between; align-items: center; margin: 10px 0 6px;">
                <h4 style="margin: 0;">Descripción lista para publicar</h4>
                <button class="btn sm" type="button" (click)="copyText(ai.suggestedDescription, 'Descripción copiada')">Copiar</button>
              </div>
              <p style="background: #101420; padding: 10px; border-radius: 8px; font-size: 13px; margin: 0 0 12px;">
                {{ ai.suggestedDescription }}
              </p>

              @if (ai.suggestedHashtags?.length) {
                <div style="display: flex; justify-content: space-between; align-items: center; margin: 10px 0 6px;">
                  <h4 style="margin: 0;">Hashtags sugeridos</h4>
                  <button class="btn sm" type="button" (click)="copyText(ai.suggestedHashtags!.join(' '), 'Hashtags copiados')">Copiar</button>
                </div>
                <div class="actions-row" style="margin-bottom: 12px;">
                  @for (tag of ai.suggestedHashtags; track tag) {
                    <span class="badge info">{{ tag }}</span>
                  }
                </div>
              }

              <h4 style="margin: 10px 0 6px;">Mejoras editoriales</h4>
              <ul style="padding-left: 18px; margin: 0 0 12px; font-size: 13px;">
                @for (e of ai.editorialImprovements; track e) {
                  <li style="margin-bottom: 4px;">{{ e }}</li>
                }
              </ul>

              <h4 style="margin: 10px 0 6px;">Mejoras técnicas del video</h4>
              <ul style="padding-left: 18px; margin: 0 0 12px; font-size: 13px;">
                @for (tech of ai.technicalImprovements; track tech) {
                  <li style="margin-bottom: 4px;">{{ tech }}</li>
                }
              </ul>
            }

            <div style="margin-top: 14px; padding-top: 12px; border-top: 1px solid var(--border);">
              <h4 style="margin: 0 0 8px;">Preguntar al asistente sobre este video</h4>
              <form style="display: flex; gap: 6px;" (ngSubmit)="askVideoQuestion()">
                <input class="input" name="aiQ" [(ngModel)]="aiQuestion" placeholder="Ej. ¿Qué falta corregir primero?">
                <button class="btn primary sm" type="submit" [disabled]="aiLoading()">Preguntar</button>
              </form>
              @if (aiChatAnswer()) {
                <p style="background: #101420; padding: 10px; border-radius: 8px; margin-top: 10px; font-size: 13px;">
                  {{ aiChatAnswer() }}
                </p>
              }
            </div>
          }
        </div>
      </div>
    }
  `
})
export class ReviewRoomPageComponent implements OnInit, OnDestroy {
  @ViewChild('videoEl') videoRef?: ElementRef<HTMLVideoElement>;
  @ViewChild('canvasEl') canvasRef?: ElementRef<HTMLCanvasElement>;
  @ViewChild('imaContainer') imaContainerRef?: ElementRef<HTMLDivElement>;

  readonly version = signal<VideoVersion | null>(null);
  readonly video = signal<VideoItem | null>(null);
  readonly allVersions = signal<VideoVersion[]>([]);
  readonly streamUrl = signal('');
  readonly annotations = signal<AnnotationView[]>([]);
  readonly selectedNote = signal<AnnotationView | null>(null);
  readonly comments = signal<CommentView[]>([]);
  readonly currentTimeMs = signal(0);
  readonly drawingMode = signal(false);
  readonly sideTab = signal<'notes' | 'ai'>('notes');

  // Estado Google IMA SDK + Pre-roll
  readonly prerollDecision = signal<AdDecision | null>(null);
  readonly imaSdkActive = signal(false);
  readonly fallbackAdActive = signal(false);
  readonly skipCountdown = signal(5);
  prerollHandledForVersion = false;
  private countdownTimer: any;
  private adsManager: any;
  private imaTimer: any;

  // Estado dibujo normalizado 0..1 compatible con JacksonGeometryPolicy
  readonly palette = ['#7c6cff', '#ef4444', '#10b981', '#f59e0b'];
  strokeColor = '#7c6cff';
  draftPaths: number[][][] = [];
  draftColors: string[] = [];
  private activeStroke: number[][] | null = null;

  newNoteText = '';
  replyText = '';

  // Estado Asistente IA Local
  readonly aiLoading = signal(false);
  readonly aiAnalysis = signal<VideoAiAnalysis | null>(null);
  aiQuestion = '';
  readonly aiChatAnswer = signal('');

  constructor(
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly api: ApiService,
    private readonly toasts: ToastService
  ) {}

  ngOnInit(): void {
    this.route.paramMap.subscribe(async params => {
      const id = params.get('id');
      if (id) await this.loadVersion(id);
    });
  }

  ngOnDestroy(): void {
    if (this.countdownTimer) clearInterval(this.countdownTimer);
    clearTimeout(this.imaTimer);
    if (this.adsManager) {
      try { this.adsManager.destroy(); } catch {}
    }
  }

  async loadVersion(versionId: string): Promise<void> {
    this.prerollHandledForVersion = false;
    this.aiAnalysis.set(null);
    this.selectedNote.set(null);
    try {
      const ver = await this.api.getVersion(versionId);
      this.version.set(ver);

      const [vid, list, stream, notes] = await Promise.all([
        this.api.getVideo(ver.videoId),
        this.api.getVideoVersions(ver.videoId),
        this.api.getStreamLink(ver.id),
        this.api.getAnnotations(ver.id)
      ]);
      this.video.set(vid);
      this.allVersions.set(list);
      this.streamUrl.set(stream.url);
      this.annotations.set(notes);

      // Consultar al microservicio de anuncios si corresponde pre-roll de Google IMA SDK
      this.api.getAdDecision('video_preroll', vid.projectId).then(decision => {
        this.prerollDecision.set(decision);
      }).catch(() => {});

      // Si las revisiones ya están completadas (0 pendientes), precarga la recomendación IA automáticamente
      const openCount = notes.filter(n => n.status !== 'RESOLVED').length;
      if (openCount === 0) {
        this.runAiAnalysis();
      }
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo abrir la sala de revisión', 'error');
    }
  }

  switchVersion(versionId: string): void {
    this.router.navigate(['/versions', versionId]);
  }

  onTimeUpdate(): void {
    const el = this.videoRef?.nativeElement;
    if (!el) return;
    this.currentTimeMs.set(Math.round(el.currentTime * 1000));
  }

  stepFrame(direction: number): void {
    const el = this.videoRef?.nativeElement;
    if (!el) return;
    el.pause();
    el.currentTime = Math.max(0, el.currentTime + direction * (1 / 30));
    this.onTimeUpdate();
  }

  // ---- Integración oficial Google IMA SDK (VAST) con respaldo resiliente ----

  onVideoPlayAttempt(): void {
    const decision = this.prerollDecision();
    if (this.prerollHandledForVersion || !decision || !decision.showAd) {
      return;
    }
    this.prerollHandledForVersion = true;
    const videoEl = this.videoRef?.nativeElement;
    if (videoEl) videoEl.pause();

    if (window.google?.ima && this.imaContainerRef?.nativeElement && videoEl && decision.imaVastTagUrl) {
      this.launchGoogleImaSdk(decision, videoEl, this.imaContainerRef.nativeElement);
    } else {
      this.launchFallbackPreroll(decision);
    }
  }

  private launchGoogleImaSdk(decision: AdDecision, videoEl: HTMLVideoElement, adContainer: HTMLDivElement): void {
    let failed = false;
    const useFallback = () => {
      if (failed) return;
      failed = true;
      clearTimeout(this.imaTimer);
      try { this.adsManager?.destroy(); } catch {}
      this.imaSdkActive.set(false);
      this.launchFallbackPreroll(decision);
    };
    // Un bloqueador o la CSP pueden dejar a IMA sin responder ni emitir AD_ERROR.
    this.imaTimer = setTimeout(useFallback, 8000);
    try {
      this.imaSdkActive.set(true);
      adContainer.innerHTML = '';
      const ima = window.google.ima;
      const displayContainer = new ima.AdDisplayContainer(adContainer, videoEl);
      displayContainer.initialize();

      const adsLoader = new ima.AdsLoader(displayContainer);
      adsLoader.addEventListener(ima.AdsManagerLoadedEvent.Type.ADS_MANAGER_LOADED, (loadedEvt: any) => {
        if (failed) return;
        this.adsManager = loadedEvt.getAdsManager(videoEl);

        this.adsManager.addEventListener(ima.AdEvent.Type.STARTED, () => {
          clearTimeout(this.imaTimer);
          this.reportPrerollEvent('STARTED', 'GOOGLE_IMA', decision.fallbackCreative?.id);
        });
        this.adsManager.addEventListener(ima.AdEvent.Type.SKIPPED, () => {
          this.reportPrerollEvent('SKIPPED', 'GOOGLE_IMA', decision.fallbackCreative?.id);
        });
        this.adsManager.addEventListener(ima.AdEvent.Type.COMPLETE, () => {
          this.reportPrerollEvent('COMPLETED', 'GOOGLE_IMA', decision.fallbackCreative?.id);
        });
        this.adsManager.addEventListener(ima.AdEvent.Type.CLICK, () => {
          this.reportPrerollEvent('CLICKED', 'GOOGLE_IMA', decision.fallbackCreative?.id);
        });
        this.adsManager.addEventListener(ima.AdEvent.Type.ALL_ADS_COMPLETED, () => {
          this.imaSdkActive.set(false);
          videoEl.play().catch(() => {});
        });
        this.adsManager.addEventListener(ima.AdErrorEvent.Type.AD_ERROR, useFallback);

        try {
          this.adsManager.init(videoEl.clientWidth || 640, videoEl.clientHeight || 360, ima.ViewMode.NORMAL);
          this.adsManager.start();
        } catch {
          useFallback();
        }
      });

      adsLoader.addEventListener(ima.AdErrorEvent.Type.AD_ERROR, useFallback);

      const adsRequest = new ima.AdsRequest();
      adsRequest.adTagUrl = decision.imaVastTagUrl;
      adsRequest.linearAdSlotWidth = videoEl.clientWidth || 640;
      adsRequest.linearAdSlotHeight = videoEl.clientHeight || 360;
      adsLoader.requestAds(adsRequest);
    } catch {
      useFallback();
    }
  }

  private launchFallbackPreroll(decision: AdDecision): void {
    this.fallbackAdActive.set(true);
    this.skipCountdown.set(decision.skipAfterSeconds || 5);
    this.reportPrerollEvent('STARTED', 'FRAMENOTE_VAST', decision.fallbackCreative?.id);

    if (this.countdownTimer) clearInterval(this.countdownTimer);
    this.countdownTimer = setInterval(() => {
      const next = this.skipCountdown() - 1;
      this.skipCountdown.set(Math.max(0, next));
      if (next <= 0) clearInterval(this.countdownTimer);
    }, 1000);
  }

  skipPrerollFallback(campaignId?: string): void {
    if (this.countdownTimer) clearInterval(this.countdownTimer);
    this.fallbackAdActive.set(false);
    this.reportPrerollEvent('SKIPPED', 'FRAMENOTE_VAST', campaignId);
    this.videoRef?.nativeElement.play().catch(() => {});
  }

  clickPrerollFallback(targetUrl: string, campaignId?: string): void {
    this.reportPrerollEvent('CLICKED', 'FRAMENOTE_VAST', campaignId);
    if (targetUrl.startsWith('#/')) {
      this.router.navigateByUrl(targetUrl.slice(1));
    } else {
      window.open(targetUrl, '_blank', 'noopener');
    }
  }

  private reportPrerollEvent(eventType: string, provider: string, campaignId?: string): void {
    this.api.recordAdEvent({
      eventType,
      placement: 'video_preroll',
      provider,
      campaignId,
      videoVersionId: this.version()?.id
    }).catch(() => {});
  }

  // ---- Dibujo sobre Canvas (formato {"paths":[[[x,y],...]],"colors":["#rrggbb"]}) ----

  toggleDrawing(): void {
    const next = !this.drawingMode();
    this.drawingMode.set(next);
    if (next) {
      this.videoRef?.nativeElement.pause();
    }
  }

  startStroke(event: PointerEvent): void {
    if (!this.drawingMode()) return;
    const pt = this.normalizedPoint(event);
    this.activeStroke = [pt];
    this.draftPaths.push(this.activeStroke);
    this.draftColors.push(this.strokeColor);
  }

  moveStroke(event: PointerEvent): void {
    if (!this.drawingMode() || !this.activeStroke) return;
    this.activeStroke.push(this.normalizedPoint(event));
    this.redrawCanvas(this.draftPaths, this.draftColors);
  }

  endStroke(): void {
    if (!this.activeStroke) return;
    if (this.activeStroke.length < 2) {
      this.draftPaths.pop();
      this.draftColors.pop();
    }
    this.activeStroke = null;
    this.redrawCanvas(this.draftPaths, this.draftColors);
  }

  clearDraftDrawing(): void {
    this.draftPaths = [];
    this.draftColors = [];
    this.redrawCanvas([], []);
  }

  private normalizedPoint(event: PointerEvent): [number, number] {
    const canvas = this.canvasRef!.nativeElement;
    const rect = canvas.getBoundingClientRect();
    const x = Math.min(1, Math.max(0, Number(((event.clientX - rect.left) / rect.width).toFixed(4))));
    const y = Math.min(1, Math.max(0, Number(((event.clientY - rect.top) / rect.height).toFixed(4))));
    return [x, y];
  }

  private redrawCanvas(paths: number[][][], colors: string[]): void {
    const canvas = this.canvasRef?.nativeElement;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.lineWidth = 4;

    paths.forEach((stroke, idx) => {
      if (stroke.length < 2) return;
      ctx.strokeStyle = colors[idx] || '#7c6cff';
      ctx.beginPath();
      ctx.moveTo(stroke[0][0] * canvas.width, stroke[0][1] * canvas.height);
      for (let i = 1; i < stroke.length; i++) {
        ctx.lineTo(stroke[i][0] * canvas.width, stroke[i][1] * canvas.height);
      }
      ctx.stroke();
    });
  }

  async submitAnnotation(): Promise<void> {
    const ver = this.version();
    if (!ver) return;
    const text = this.newNoteText.trim();
    const hasDrawing = this.draftPaths.length > 0;
    if (!text && !hasDrawing) {
      this.toasts.show('Escribe un comentario o dibuja sobre el fotograma.', 'error');
      return;
    }

    const geometryJson = hasDrawing
      ? JSON.stringify({ paths: this.draftPaths, colors: this.draftColors })
      : null;

    try {
      const created = await this.api.createAnnotation(ver.id, {
        timestampMs: Math.min(ver.durationMs, this.currentTimeMs()),
        text: text || null,
        geometryJson
      });
      this.annotations.update(list => [...list, created].sort((a, b) => a.timestampMs - b.timestampMs));
      this.newNoteText = '';
      this.clearDraftDrawing();
      this.drawingMode.set(false);
      this.toasts.show('Observación guardada.', 'success');
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo guardar la observación', 'error');
    }
  }

  async selectAnnotation(note: AnnotationView): Promise<void> {
    this.selectedNote.set(note);
    const el = this.videoRef?.nativeElement;
    if (el) {
      el.pause();
      el.currentTime = note.timestampMs / 1000;
    }
    if (note.geometryJson) {
      try {
        const parsed = JSON.parse(note.geometryJson);
        this.redrawCanvas(parsed.paths || [], parsed.colors || []);
      } catch {
        this.redrawCanvas([], []);
      }
    } else {
      this.redrawCanvas([], []);
    }
    this.comments.set(await this.api.getComments(note.id).catch(() => []));
  }

  async updateNoteStatus(note: AnnotationView, state: string, ev: Event): Promise<void> {
    ev.stopPropagation();
    try {
      const updated = await this.api.changeAnnotationStatus(note.id, state);
      this.annotations.update(list => list.map(item => (item.id === updated.id ? updated : item)));
      this.toasts.show('Estado actualizado.', 'success');
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No tienes permiso para cambiar el estado', 'error');
    }
  }

  async removeNote(note: AnnotationView, ev: Event): Promise<void> {
    ev.stopPropagation();
    try {
      await this.api.deleteAnnotation(note.id);
      this.annotations.update(list => list.filter(i => i.id !== note.id));
      if (this.selectedNote()?.id === note.id) this.selectedNote.set(null);
      this.redrawCanvas([], []);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo eliminar', 'error');
    }
  }

  async submitComment(annotationId: string): Promise<void> {
    if (!this.replyText.trim()) return;
    try {
      const created = await this.api.addComment(annotationId, this.replyText.trim());
      this.comments.update(list => [...list, created]);
      this.replyText = '';
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo comentar', 'error');
    }
  }

  openAnnotationsCount(): number {
    return this.annotations().filter(n => n.status !== 'RESOLVED').length;
  }

  downloadVideoAndSuggest(): void {
    const url = this.streamUrl();
    const ver = this.version();
    if (url && ver) {
      const a = document.createElement('a');
      a.href = url;
      a.download = `${this.video()?.title || 'video'}-v${ver.version}.mp4`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      this.toasts.show('Descarga iniciada. Revisa el paquete IA sugerido para publicar.', 'success');
    }
    this.sideTab.set('ai');
    if (!this.aiAnalysis()) {
      this.runAiAnalysis();
    }
  }

  copyText(text: string, label: string): void {
    navigator.clipboard?.writeText(text).then(() => {
      this.toasts.show(label, 'success');
    }).catch(() => {});
  }

  // ---- Asistente IA (OpenAI GPT-4o-mini) ----

  async runAiAnalysis(): Promise<void> {
    const ver = this.version();
    if (!ver) return;
    this.aiLoading.set(true);
    try {
      const res = await this.api.analyzeVideoVersionWithAi(ver.id);
      this.aiAnalysis.set(res);
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'Error al consultar servicio-asistente', 'error');
    } finally {
      this.aiLoading.set(false);
    }
  }

  async askVideoQuestion(): Promise<void> {
    const ver = this.version();
    if (!ver || !this.aiQuestion.trim()) return;
    this.aiLoading.set(true);
    try {
      const res = await this.api.askAssistant(this.aiQuestion.trim(), ver.id);
      this.aiChatAnswer.set(res.answer);
      this.aiQuestion = '';
    } catch (e: any) {
      this.toasts.show(e?.error?.error || 'No se pudo consultar al asistente', 'error');
    } finally {
      this.aiLoading.set(false);
    }
  }

  formatMs(ms: number): string {
    const total = Math.max(0, Math.floor((ms || 0) / 1000));
    const m = Math.floor(total / 60);
    const s = total % 60;
    return `${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}`;
  }
}
