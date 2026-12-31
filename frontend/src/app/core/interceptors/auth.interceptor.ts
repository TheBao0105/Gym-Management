import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Observable, catchError, finalize, shareReplay, switchMap, throwError } from 'rxjs';
import { AuthService } from '../services/auth.service';
import { I18nService } from '../services/ui/i18n.service';
import { environment } from '../../../environments/environment';

let refreshInFlight$: Observable<string> | null = null;

const PUBLIC_PATHS = ['/public/packages', '/auth/login', '/auth/register', '/auth/reset-password', '/auth/refresh'];

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(environment.apiUrl)) {
    return next(req);
  }

  const authService = inject(AuthService);
  const i18n = inject(I18nService);
  const isPublic = PUBLIC_PATHS.some(path => req.url.endsWith(path));
  const accessToken = authService.getAccessToken();
  const headers: Record<string, string> = {
    'Accept-Language': i18n.lang()
  };
  if (!isPublic && accessToken) {
    headers['Authorization'] = `Bearer ${accessToken}`;
  }

  const authReq = req.clone({ setHeaders: headers });

  return next(authReq).pipe(
    catchError((error: HttpErrorResponse) => {
      if (error.status !== 401 || isPublic) {
        return throwError(() => error);
      }

      if (!authService.getRefreshToken()) {
        authService.clearSessionAndRedirect();
        return throwError(() => error);
      }

      const latestAccessToken = authService.getAccessToken();
      if (latestAccessToken && latestAccessToken !== accessToken) {
        return next(
          req.clone({
            setHeaders: {
              'Accept-Language': i18n.lang(),
              Authorization: `Bearer ${latestAccessToken}`
            }
          })
        );
      }

      if (!refreshInFlight$) {
        refreshInFlight$ = authService.refreshToken().pipe(
          finalize(() => {
            refreshInFlight$ = null;
          }),
          shareReplay(1)
        );
      }

      return refreshInFlight$.pipe(
        switchMap((newToken) =>
          next(
            req.clone({
              setHeaders: {
                'Accept-Language': i18n.lang(),
                Authorization: `Bearer ${newToken}`
              }
            })
          )
        )
      );
    })
  );
};
