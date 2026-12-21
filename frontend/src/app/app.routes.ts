import { Routes } from '@angular/router';
import { adminGuard, authGuard } from './core/auth.guard';
import { AuthPageComponent } from './pages/auth.page';
import { DashboardPageComponent } from './pages/dashboard.page';
import { ProjectPageComponent } from './pages/project.page';
import { VideoVersionsPageComponent } from './pages/video-versions.page';
import { ReviewRoomPageComponent } from './pages/review-room.page';
import { AssistantPageComponent } from './pages/assistant.page';
import { AdsMonetizationPageComponent } from './pages/ads.page';
import { BillingPageComponent } from './pages/billing.page';
import { NotificationsPageComponent } from './pages/notifications.page';
import { ProfilePageComponent } from './pages/profile.page';

export const routes: Routes = [
  { path: 'login', component: AuthPageComponent, data: { mode: 'login' } },
  { path: 'register', component: AuthPageComponent, data: { mode: 'register' } },
  { path: 'forgot', component: AuthPageComponent, data: { mode: 'forgot' } },
  { path: 'reset', component: AuthPageComponent, data: { mode: 'reset' } },
  { path: '', component: DashboardPageComponent, canActivate: [authGuard] },
  { path: 'projects/:id', component: ProjectPageComponent, canActivate: [authGuard] },
  { path: 'videos/:id', component: VideoVersionsPageComponent, canActivate: [authGuard] },
  { path: 'versions/:id', component: ReviewRoomPageComponent, canActivate: [authGuard] },
  { path: 'assistant', component: AssistantPageComponent, canActivate: [authGuard] },
  { path: 'ads', component: AdsMonetizationPageComponent, canActivate: [authGuard, adminGuard] },
  { path: 'billing', component: BillingPageComponent, canActivate: [authGuard] },
  { path: 'notifications', component: NotificationsPageComponent, canActivate: [authGuard] },
  { path: 'profile', component: ProfilePageComponent, canActivate: [authGuard] },
  { path: '**', redirectTo: '' }
];
