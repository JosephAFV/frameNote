import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { AuthService } from './auth.service';

/**
 * Interceptor Angular que adjunta el JWT emitido por el API Gateway y renueva automáticamente la sesión ante un 401.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const router = inject(Router);

  const token = auth.token();
  const isApi = req.url.startsWith('/api/');
  const isAuthEndpoint = req.url.startsWith('/api/auth/');

  const authReq = isApi && token && !req.headers.has('Authorization')
    ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` }, withCredentials: true })
    : req.clone({ withCredentials: true });

  return next(authReq).pipe(
    catchError((err: HttpErrorResponse) => {
      if (err.status === 401 && isApi && !isAuthEndpoint && !req.headers.has('X-Retry-After-Refresh')) {
        return from(auth.tryRefreshSession()).pipe(
          switchMap(refreshed => {
            if (refreshed && auth.token()) {
              const retried = req.clone({
                setHeaders: {
                  Authorization: `Bearer ${auth.token()}`,
                  'X-Retry-After-Refresh': '1'
                },
                withCredentials: true
              });
              return next(retried);
            }
            auth.setToken(null);
            router.navigateByUrl('/login');
            return throwError(() => err);
          })
        );
      }
      return throwError(() => err);
    })
  );
};
