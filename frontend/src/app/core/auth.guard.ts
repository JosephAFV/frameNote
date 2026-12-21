import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

export const authGuard: CanActivateFn = async (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);

  const urlParams = new URLSearchParams(state.url.split('?')[1] || '');
  const invite = urlParams.get('invite');
  if (invite) {
    sessionStorage.setItem('fn_pending_invite', invite);
  }

  if (auth.isAuthenticated()) {
    return true;
  }
  const recovered = await auth.tryRefreshSession();
  if (recovered) {
    return true;
  }
  return router.createUrlTree(['/login']);
};

export const adminGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (!auth.profile()) {
    await auth.refreshProfileAndUnread();
  }
  return auth.isPlatformAdmin() ? true : router.createUrlTree(['/']);
};
