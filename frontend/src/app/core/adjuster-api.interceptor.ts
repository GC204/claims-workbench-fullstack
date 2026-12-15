import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AdjusterSessionService } from './adjuster-session.service';
import { ErrorService } from './error.service';

export const adjusterApiInterceptor: HttpInterceptorFn = (request, next) => {
  const adjusterSession = inject(AdjusterSessionService);
  const errorService = inject(ErrorService);
  const outgoingRequest = request.clone({
    setHeaders: {
      'X-Adjuster-Id': adjusterSession.selectedAdjusterId(),
      'X-Request-Id': globalThis.crypto.randomUUID(),
    },
  });

  return next(outgoingRequest).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse) {
        const appError = errorService.fromHttpError(error);
        if (appError) {
          return throwError(() => appError);
        }
      }

      return throwError(() => error);
    }),
  );
};
