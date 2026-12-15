import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { describe, expect, it } from 'vitest';
import { AppError } from './app-error';
import { ErrorService } from './error.service';

describe('ErrorService', () => {
  const service = new ErrorService();

  it('parses application/problem+json into a typed AppError', () => {
    const response = new HttpErrorResponse({
      status: 422,
      statusText: 'Unprocessable Entity',
      headers: new HttpHeaders({ 'Content-Type': 'application/problem+json' }),
      error: {
        type: 'about:blank',
        title: 'Unprocessable Entity',
        status: 422,
        detail: 'A rejection note is required.',
      },
    });

    const appError = service.fromHttpError(response);

    expect(appError).toBeInstanceOf(AppError);
    expect(appError?.problem.detail).toBe('A rejection note is required.');
    expect(service.messageFor(response)).toBe('A rejection note is required.');
  });

  it('does not treat malformed problem details as a typed problem', () => {
    const response = new HttpErrorResponse({
      status: 500,
      headers: new HttpHeaders({ 'Content-Type': 'application/problem+json' }),
      error: { title: 'Missing required fields' },
    });

    expect(service.fromHttpError(response)).toBeNull();
  });
});
