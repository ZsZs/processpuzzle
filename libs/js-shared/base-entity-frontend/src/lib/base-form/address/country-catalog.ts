import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { RUNTIME_CONFIGURATION, serviceRootOf } from '@processpuzzle/util';
import { ENTITY_SERVICE_ROOT_KEY } from '../../base-entity-definition/entity-definition.service';
import { COUNTRY_CODES } from './countries';

/** The contract's own page size limit is ample for the ~250 countries of the platform's list. */
const PAGE_SIZE = 300;

/**
 * The countries an address offers. The platform keeps them as the `country` records of the platform common, which every
 * organization reads at its own path; until those are read — or when they are not, or hold nothing — the built-in ISO list
 * is offered, so an address is never without countries.
 */
@Injectable({ providedIn: 'root' })
export class CountryCatalog {
  private readonly httpClient = inject(HttpClient);
  private readonly runtimeConfiguration = inject(RUNTIME_CONFIGURATION, { optional: true });
  private readonly loaded = signal<readonly string[]>(COUNTRY_CODES);
  private requested = false;

  /** The codes an address offers, reactive: they change once the platform's records have been read. */
  readonly codes = this.loaded.asReadonly();

  /** Reads the platform's countries, once. A failure keeps the built-in list. */
  load(): void {
    if (this.requested) return;
    this.requested = true;
    const root = serviceRootOf(this.runtimeConfiguration, ENTITY_SERVICE_ROOT_KEY);
    if (!root) return;
    this.httpClient.get<unknown>(`${root}/entities/country`, { params: { size: PAGE_SIZE } }).subscribe({
      next: (response) => {
        const codes = codesOf(response);
        if (codes.length > 0) this.loaded.set(codes);
      },
      error: () => undefined,
    });
  }
}

/** The codes of a response: the `code` of each record, whether it is the contract's page or a bare array. */
export function codesOf(response: unknown): string[] {
  const records = Array.isArray(response) ? response : (response as { content?: unknown } | null)?.content;
  if (!Array.isArray(records)) return [];
  return records
    .map((record: unknown) => (record as { code?: unknown } | null)?.code)
    .filter((code): code is string => typeof code === 'string' && /^[A-Z]{2}$/.test(code));
}
