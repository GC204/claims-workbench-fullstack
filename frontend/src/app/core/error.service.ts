import { Injectable } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { ProblemDetails } from '../api/models/problem-details';
import { AppError } from './app-error';

@Injectable({ providedIn: 'root' })
export class ErrorService {
  fromHttpError(error: HttpErrorResponse): AppError | null {
    const contentType = error.headers.get('Content-Type')?.toLowerCase();
    if (!contentType?.includes('application/problem+json') || !isProblemDetails(error.error)) {
      return null;
    }

    return new AppError(error.error, error.status);
  }

  messageFor(error: unknown): string {
    if (error instanceof AppError) {
      const fieldErrors = error.problem.errors?.map(({ message }) => message);
      return fieldErrors?.length
        ? fieldErrors.join(' ')
        : error.problem.detail || error.problem.title;
    }

    if (error instanceof HttpErrorResponse) {
      const problemError = this.fromHttpError(error);
      if (problemError) {
        return this.messageFor(problemError);
      }

      return error.message || `Request failed with status ${error.status}.`;
    }

    if (error instanceof Error) {
      return error.message;
    }

    return 'An unexpected error occurred.';
  }
}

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
