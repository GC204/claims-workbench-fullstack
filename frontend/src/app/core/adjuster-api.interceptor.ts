import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { ProblemDetails } from '../api/models/problem-details';
import { AdjusterSessionService } from './adjuster-session.service';
import { AppError } from './app-error';

export const adjusterApiInterceptor: HttpInterceptorFn = (request, next) => {
  const adjusterSession = inject(AdjusterSessionService);
  const outgoingRequest = request.clone({
    setHeaders: {
      'X-Adjuster-Id': adjusterSession.selectedAdjusterId(),
      'X-Request-Id': globalThis.crypto.randomUUID(),
    },
  });

  return next(outgoingRequest).pipe(
    catchError((error: unknown) => {
      if (
        error instanceof HttpErrorResponse
        && error.headers.get('Content-Type')?.toLowerCase().includes('application/problem+json')
        && isProblemDetails(error.error)
      ) {
        return throwError(() => new AppError(error.error, error.status));
      }

      return throwError(() => error);
    }),
  );
};

function isProblemDetails(value: unknown): value is ProblemDetails {
  if (!isRecord(value)) {
    return false;
  }

  const hasRequiredFields =
    typeof value['type'] === 'string'
    && typeof value['title'] === 'string'
    && typeof value['status'] === 'number';
  const hasOptionalStringFields = ['detail', 'instance', 'request_id'].every(
    (key) => value[key] === undefined || typeof value[key] === 'string',
  );
  const errors = value['errors'];
  const hasValidErrors =
    errors === undefined
    || (Array.isArray(errors)
      && errors.every(
        (item) =>
          isRecord(item)
          && typeof item['field'] === 'string'
          && typeof item['message'] === 'string',
      ));

  return hasRequiredFields && hasOptionalStringFields && hasValidErrors;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}
