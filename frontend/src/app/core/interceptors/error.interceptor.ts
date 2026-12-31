import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { I18nService } from '../services/ui/i18n.service';
import { ToastService } from '../services/ui/toast.service';

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const toast = inject(ToastService);
  const i18n = inject(I18nService);

  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      if (error.status === 0) {
        toast.error(i18n.t('notification.networkErrorTitle'), i18n.t('notification.networkErrorMsg'));
      } else if (error.status === 403) {
        const msg = error.error?.message || i18n.t('notification.forbiddenMsg');
        toast.error(i18n.t('notification.forbiddenTitle'), msg);
      } else if (error.status >= 500) {
        const msg = error.error?.message || i18n.t('notification.serverErrorMsg');
        toast.error(i18n.t('notification.serverErrorTitle'), msg);
      }
      return throwError(() => error);
    })
  );
};
