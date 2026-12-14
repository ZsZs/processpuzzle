import { HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { ErrorHandler, inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { httpErrorId } from './error-response';

/**
 * Statuses a request expects and handles itself, so they are not reported as errors. They are still
 * rethrown, so the caller remains responsible for handling them.
 */
export const EXPECTED_ERROR_STATUSES = new HttpContextToken<readonly number[]>(() => []);

/** Stable API error identifiers a request expects and handles itself; the response is still rethrown. */
export const EXPECTED_ERROR_IDS = new HttpContextToken<readonly string[]>(() => []);

export const centralHttpErrorInterceptor: HttpInterceptorFn = (request, next) => {
  const errorHandler = inject(ErrorHandler);
  const expectedStatuses = request.context.get(EXPECTED_ERROR_STATUSES);
  const expectedIds = request.context.get(EXPECTED_ERROR_IDS);

  return next(request).pipe(
    catchError((error: unknown) => {
      const expected =
        error instanceof HttpErrorResponse &&
        (expectedStatuses.includes(error.status) || expectedIds.includes(httpErrorId(error) ?? ''));
      if (!expected) errorHandler.handleError(error);
      return throwError(() => error);
    }),
  );
};
