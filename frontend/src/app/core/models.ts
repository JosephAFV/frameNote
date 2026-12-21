export interface Profile {
  id: string;
  email: string;
  name: string;
  hasPassword: boolean;
  googleLinked: boolean;
  createdAt: string;
}

export interface WorkspaceAccess {
  id: string;
  name: string;
  role: string;
}

export interface WorkspaceUsage {
  plan: string;
  planName: string;
  planExpiresAt?: string;
  usedBytes: number;
  maxBytes: number;
  maxProjects: number;
  maxFileBytes: number;
}

export interface Project {
  id: string;
  workspaceId: string;
  name: string;
  client?: string;
  description?: string;
  dueDate?: string;
  status: string;
  createdAt: string;
}

export interface ProjectCard {
  project: Project;
  role: string;
  workspaceName: string;
  overdue: boolean;
}

export interface VideoItem {
  id: string;
  projectId: string;
  title: string;
  status: string;
  createdAt: string;
}

export interface VideoVersion {
  id: string;
  videoId: string;
  version: number;
  durationMs: number;
  sizeBytes: number;
  status: string;
  changeNotes?: string;
  originalFormat?: string;
  mimeType?: string;
  videoCodec?: string;
  width?: number;
  height?: number;
  createdAt: string;
}

export interface SupportedFormat {
  code: string;
  extension: string;
  mimeType: string;
  browserNative: boolean;
  description: string;
}

export interface AnnotationView {
  id: string;
  versionId: string;
  authorId: string;
  authorName: string;
  timestampMs: number;
  x?: number | null;
  y?: number | null;
  text?: string | null;
  geometryJson?: string | null;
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

export interface ReviewSummary {
  open: number;
  inProgress: number;
  resolved: number;
  unresolved: number;
  progress: number;
  videos: Array<{
    videoId: string;
    videoTitle: string;
    versionId: string;
    version: number;
    open: number;
    inProgress: number;
    resolved: number;
  }>;
}

export interface NotificationItem {
  id: string;
  message: string;
  link?: string | null;
  read: boolean;
  createdAt: string;
}

export interface AdDecision {
  showAd: boolean;
  plan: string;
  placement: string;
  reason?: string;
  provider?: string;
  imaVastTagUrl?: string;
  localVastXmlUrl?: string;
  skipAfterSeconds?: number;
  nextAvailableInSeconds?: number;
  adsense?: { clientId: string; slotId: string } | null;
  creative?: AdCampaign;
  fallbackCreative?: AdCampaign;
}

export interface AdCampaign {
  id: string;
  sponsor: string;
  title: string;
  headline: string;
  ctaText: string;
  targetUrl: string;
  badge: string;
  accentColor?: string;
  skipAfterSeconds?: number;
}

export interface AssistantRecommendation {
  projectId: string;
  projectName: string;
  client?: string;
  status: string;
  role: string;
  dueDate?: string;
  overdue: boolean;
  priorityScore: number;
  priorityLevel: string;
  reasons: string[];
  deepLink: string;
  recommendedVideo?: { videoId: string; videoTitle: string; versionId: string; version: number } | null;
}

export interface VideoAiAnalysis {
  id?: string;
  engine: string;
  suggestedTitles: string[];
  suggestedDescription: string;
  suggestedHashtags?: string[];
  technicalImprovements: string[];
  editorialImprovements: string[];
  readyForRelease?: boolean;
  stats?: {
    openAnnotations: number;
    resolvedAnnotations: number;
    originalFormat: string;
    durationFormatted: string;
  };
  createdAt?: string;
}
