import { HttpClient, HttpEventType } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import {
  AdCampaign,
  AdDecision,
  AnnotationView,
  AssistantRecommendation,
  CommentView,
  NotificationItem,
  Profile,
  Project,
  ProjectCard,
  ReviewSummary,
  SupportedFormat,
  VideoAiAnalysis,
  VideoItem,
  VideoVersion,
  WorkspaceAccess,
  WorkspaceUsage
} from './models';

@Injectable({ providedIn: 'root' })
export class ApiService {
  constructor(private readonly http: HttpClient) {}

  // Identidad / Cuentas
  login(body: { email: string; password: string; invitation?: string | null }) {
    return firstValueFrom(this.http.post<any>('/api/auth/login', body));
  }
  register(body: { name: string; email: string; password: string; invitation?: string | null }) {
    return firstValueFrom(this.http.post<any>('/api/auth/register', body));
  }
  loginWithGoogle(body: { credential: string; invitation?: string | null }) {
    return firstValueFrom(this.http.post<any>('/api/auth/google', body));
  }
  forgotPassword(email: string) {
    return firstValueFrom(this.http.post<{ message: string }>('/api/auth/password/forgot', { email }));
  }
  resetPassword(token: string, password: string) {
    return firstValueFrom(this.http.post<{ message: string }>('/api/auth/password/reset', { token, password }));
  }
  getMe() {
    return firstValueFrom(this.http.get<Profile>('/api/me'));
  }
  renameMe(name: string) {
    return firstValueFrom(this.http.patch<Profile>('/api/me', { name }));
  }
  changePassword(currentPassword: string, newPassword: string) {
    return firstValueFrom(this.http.post<any>('/api/me/password', { currentPassword, newPassword }));
  }

  // Espacios y Proyectos
  getWorkspaces() {
    return firstValueFrom(this.http.get<WorkspaceAccess[]>('/api/workspace-access'));
  }
  getWorkspaceUsage(workspaceId: string) {
    return firstValueFrom(this.http.get<WorkspaceUsage>(`/api/workspaces/${workspaceId}/usage`));
  }
  getDashboardProjects() {
    return firstValueFrom(this.http.get<ProjectCard[]>('/api/projects'));
  }
  createProject(workspaceId: string, body: { name: string; client?: string; description?: string; dueDate?: string | null }) {
    return firstValueFrom(this.http.post<Project>(`/api/workspaces/${workspaceId}/projects`, body));
  }
  getProjectAccess(projectId: string) {
    return firstValueFrom(this.http.get<{ project: Project; role: string }>(`/api/projects/${projectId}/access`));
  }
  updateProject(projectId: string, body: { name: string; client?: string; description?: string; dueDate?: string | null }) {
    return firstValueFrom(this.http.patch<Project>(`/api/projects/${projectId}`, body));
  }
  changeProjectStatus(projectId: string, state: string) {
    return firstValueFrom(this.http.patch<Project>(`/api/projects/${projectId}/status`, { state }));
  }
  deleteProject(projectId: string) {
    return firstValueFrom(this.http.delete<{ deleted: boolean }>(`/api/projects/${projectId}`));
  }
  getProjectMembers(projectId: string) {
    return firstValueFrom(this.http.get<{ members: any[]; invitations: any[] }>(`/api/projects/${projectId}/members`));
  }
  inviteMember(projectId: string, email: string, role: string) {
    return firstValueFrom(this.http.post<{ invited: boolean; message: string }>(`/api/projects/${projectId}/members`, { email, role }));
  }
  revokeMember(projectId: string, accountId: string) {
    return firstValueFrom(this.http.delete(`/api/projects/${projectId}/members/${accountId}`));
  }
  revokeInvitation(projectId: string, invitationId: string) {
    return firstValueFrom(this.http.delete(`/api/projects/${projectId}/invitations/${invitationId}`));
  }
  acceptInvitation(token: string) {
    return firstValueFrom(this.http.post<{ project: Project; role: string }>('/api/invitations/accept', { token }));
  }
  getProjectAudit(projectId: string) {
    return firstValueFrom(this.http.get<any[]>(`/api/projects/${projectId}/audit`));
  }

  // Videos Multi-Formato (MP4, WEBM, MOV, MKV, AVI)
  getSupportedFormats() {
    return firstValueFrom(this.http.get<SupportedFormat[]>('/api/videos/formats'));
  }
  getProjectVideos(projectId: string) {
    return firstValueFrom(this.http.get<VideoItem[]>(`/api/projects/${projectId}/videos`));
  }
  createVideo(projectId: string, title: string) {
    return firstValueFrom(this.http.post<VideoItem>(`/api/projects/${projectId}/videos`, { title }));
  }
  getVideo(videoId: string) {
    return firstValueFrom(this.http.get<VideoItem>(`/api/videos/${videoId}`));
  }
  deleteVideo(videoId: string) {
    return firstValueFrom(this.http.delete(`/api/videos/${videoId}`));
  }
  getVideoVersions(videoId: string) {
    return firstValueFrom(this.http.get<VideoVersion[]>(`/api/videos/${videoId}/versions`));
  }
  getVersion(versionId: string) {
    return firstValueFrom(this.http.get<VideoVersion>(`/api/versions/${versionId}`));
  }
  deleteVersion(versionId: string) {
    return firstValueFrom(this.http.delete(`/api/versions/${versionId}`));
  }
  getStreamLink(versionId: string) {
    return firstValueFrom(
      this.http.get<{ url: string; expiresAt: string; mimeType: string; originalFormat: string }>(`/api/versions/${versionId}/stream`)
    );
  }
  uploadVersion(videoId: string, file: File, changeNotes: string, durationMs: number | null, onProgress: (pct: number) => void): Promise<VideoVersion> {
    const fd = new FormData();
    fd.append('file', file);
    if (changeNotes.trim()) fd.append('changeNotes', changeNotes.trim());
    if (durationMs && durationMs > 0) fd.append('durationMs', String(Math.round(durationMs)));

    return new Promise((resolve, reject) => {
      this.http.post<VideoVersion>(`/api/videos/${videoId}/upload`, fd, {
        reportProgress: true,
        observe: 'events'
      }).subscribe({
        next: event => {
          if (event.type === HttpEventType.UploadProgress && event.total) {
            onProgress(Math.round((event.loaded / event.total) * 100));
          } else if (event.type === HttpEventType.Response && event.body) {
            resolve(event.body);
          }
        },
        error: err => reject(err)
      });
    });
  }

  // Revisiones y Dibujos
  getProjectReviewSummary(projectId: string) {
    return firstValueFrom(this.http.get<ReviewSummary>(`/api/projects/${projectId}/review-summary`));
  }
  getAnnotations(versionId: string) {
    return firstValueFrom(this.http.get<AnnotationView[]>(`/api/versions/${versionId}/annotations`));
  }
  createAnnotation(versionId: string, body: { timestampMs: number; text?: string | null; geometryJson?: string | null; x?: number | null; y?: number | null }) {
    return firstValueFrom(this.http.post<AnnotationView>(`/api/versions/${versionId}/annotations`, body));
  }
  changeAnnotationStatus(annotationId: string, state: string) {
    return firstValueFrom(this.http.patch<AnnotationView>(`/api/annotations/${annotationId}/status`, { state }));
  }
  deleteAnnotation(annotationId: string) {
    return firstValueFrom(this.http.delete(`/api/annotations/${annotationId}`));
  }
  getComments(annotationId: string) {
    return firstValueFrom(this.http.get<CommentView[]>(`/api/annotations/${annotationId}/comments`));
  }
  addComment(annotationId: string, text: string) {
    return firstValueFrom(this.http.post<CommentView>(`/api/annotations/${annotationId}/comments`, { text }));
  }

  // Notificaciones (Go + MongoDB Atlas)
  getNotifications() {
    return firstValueFrom(this.http.get<NotificationItem[]>('/api/notifications'));
  }
  markNotificationRead(id: string) {
    return firstValueFrom(this.http.post('/api/notifications/' + id + '/read', {}));
  }
  markAllNotificationsRead() {
    return firstValueFrom(this.http.post('/api/notifications/read-all', {}));
  }

  // Pagos y Planes
  getBillingOverview(workspaceId: string) {
    return firstValueFrom(this.http.get<any>(`/api/workspaces/${workspaceId}/billing`));
  }
  startCheckout(workspaceId: string, plan: string) {
    return firstValueFrom(this.http.post<{ paymentId: string; approvalUrl: string; provider: string }>(`/api/workspaces/${workspaceId}/billing/checkout`, { plan }));
  }
  capturePayment(paymentId: string) {
    return firstValueFrom(this.http.post<any>(`/api/billing/payments/${paymentId}/capture`, {}));
  }
  cancelPayment(paymentId: string) {
    return firstValueFrom(this.http.post<any>(`/api/billing/payments/${paymentId}/cancel`, {}));
  }

  // Anuncios / Monetización (Node.js + MongoDB Atlas + Redis + Google IMA SDK)
  getAdDecision(placement: 'dashboard_banner' | 'video_preroll', projectId?: string, workspaceId?: string) {
    const params = new URLSearchParams({ placement });
    if (projectId) params.set('projectId', projectId);
    if (workspaceId) params.set('workspaceId', workspaceId);
    return firstValueFrom(this.http.get<AdDecision>(`/api/ads/decision?${params.toString()}`));
  }
  recordAdEvent(body: { eventType: string; placement: string; campaignId?: string; provider?: string; videoVersionId?: string }) {
    return firstValueFrom(this.http.post<{ recorded: boolean; estimatedRevenueUsd: number }>('/api/ads/events', body));
  }
  getAdMetrics() {
    return firstValueFrom(this.http.get<any>('/api/ads/metrics'));
  }
  getAdCampaigns() {
    return firstValueFrom(this.http.get<AdCampaign[]>('/api/ads/campaigns'));
  }
  createAdCampaign(body: Partial<AdCampaign> & { placement?: string }) {
    return firstValueFrom(this.http.post<AdCampaign>('/api/ads/campaigns', body));
  }

  // Asistente IA Local (Python FastAPI + SQLite + Ollama)
  getAssistantRecommendations() {
    return firstValueFrom(
      this.http.get<{ summary: string; llmConnected: boolean; configuredModel: string; recommendations: AssistantRecommendation[] }>(
        '/api/assistant/recommendations'
      )
    );
  }
  analyzeVideoVersionWithAi(versionId: string) {
    return firstValueFrom(this.http.post<VideoAiAnalysis>(`/api/assistant/versions/${versionId}/analyze`, {}));
  }
  askAssistant(question: string, versionId?: string, projectId?: string) {
    return firstValueFrom(
      this.http.post<{ answer: string; engine: string; contextUsed: string }>('/api/assistant/chat', {
        question,
        versionId: versionId || null,
        projectId: projectId || null
      })
    );
  }
  getAssistantHistory() {
    return firstValueFrom(this.http.get<any[]>('/api/assistant/history'));
  }
}
