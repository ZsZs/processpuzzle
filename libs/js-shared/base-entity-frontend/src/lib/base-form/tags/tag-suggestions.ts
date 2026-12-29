import { InjectionToken } from '@angular/core';
import { catchError, Observable, of } from 'rxjs';

/** The suggestion source of the realm's role catalog, for attributes that hold role names. */
export const REALM_ROLE_SUGGESTIONS = 'realm-roles';

/**
 * Where a `TAGS` control gets values to offer, named by the attribute's `tagSuggestions`.
 *
 * Suggestions only help: the control still accepts any text, so a source that fails or answers empty
 * leaves a plain free-text control. base-entity names no source itself — the application binds the ones
 * it has, with `multi: true`, for example the role catalog under {@link REALM_ROLE_SUGGESTIONS}.
 */
export interface TagSuggestionSource {
  readonly key: string;
  suggestions(): Observable<readonly string[]>;
}

export const TAG_SUGGESTION_SOURCES = new InjectionToken<readonly TagSuggestionSource[]>('TAG_SUGGESTION_SOURCES');

/**
 * The values of the source a control names, or none: no source for the key, or a source that fails, offers nothing and
 * leaves the control to its own values.
 */
export function suggestionsFor(sources: readonly TagSuggestionSource[], key: string | undefined): Observable<readonly string[]> {
  const source = sources.find((candidate) => candidate.key === key);
  return source ? source.suggestions().pipe(catchError(() => of([] as readonly string[]))) : of([]);
}

/** The control's own values, then the suggested ones not already among them, each once. */
export function offeredValues(selectables: readonly { readonly value: unknown }[], suggested: readonly string[]): string[] {
  return [...new Set([...selectables.map((selectable) => String(selectable.value)), ...suggested])];
}
