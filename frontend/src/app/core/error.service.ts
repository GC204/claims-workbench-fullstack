import { Injectable } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { AppError } from './app-error';

@Injectable({ providedIn: 'root' })
export class ErrorService {
  messageFor(error: unknown): string {
    if (error instanceof AppError) {
      const fieldErrors = error.problem.errors?.map(({ message }) => message);
      return fieldErrors?.length
        ? fieldErrors.join(' ')
        : error.problem.detail || error.problem.title;
    }

    if (error instanceof HttpErrorResponse) {
      return error.message || `Request failed with status ${error.status}.`;
    }

    if (error instanceof Error) {
      return error.message;
    }

    return 'An unexpected error occurred.';
  }
}
