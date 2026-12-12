import { HttpClient, HttpContext, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { EXPECTED_ERROR_STATUSES, RUNTIME_CONFIGURATION, serviceRootOf } from '@processpuzzle/util';
import { firstValueFrom } from 'rxjs';
import { ModelMapLayoutStore, ModelMapPositions } from './model-map-layout.store';

const APP_SERVICE_ROOT_KEY = 'APP_SERVICE_ROOT';
const NOT_FOUND = 404;

/** The contract's `ModelMapLayout`: positions are rows keyed by the element, not a map. */
interface ModelMapLayoutDto {
  positions?: { elementId: string; x: number; y: number }[];
}

/**
 * Keeps the arrangement of the model map on the server, once per organization and view, so every designer of
 * the organization sees the same picture.
 *
 * A view never arranged answers 404 and reads as an empty arrangement — the map places the elements itself —
 * so that status is declared expected and not reported. Any other failed read is reported by the central
 * handler and also reads as empty: a map that cannot fetch its layout is still a usable map. A failed *save*
 * is rethrown, because the user has to learn that their arrangement was not kept.
 *
 * With no service root configured there is no host to ask, and nothing is read or written.
 */
@Injectable({ providedIn: 'root' })
export class RestModelMapLayoutStore implements ModelMapLayoutStore {
  private readonly http = inject(HttpClient);
  private readonly runtimeConfiguration = inject(RUNTIME_CONFIGURATION, { optional: true });

  async load(view: string): Promise<ModelMapPositions> {
    const url = this.urlOf(view);
    if (!url) return {};
    try {
      const layout = await firstValueFrom(this.http.get<ModelMapLayoutDto>(url, { context: this.expectNotFound() }));
      return Object.fromEntries((layout.positions ?? []).map((row) => [row.elementId, { x: row.x, y: row.y }]));
    } catch {
      return {};
    }
  }

  async save(view: string, positions: ModelMapPositions): Promise<void> {
    const url = this.urlOf(view);
    if (!url) return;
    const rows = Object.entries(positions).map(([elementId, position]) => ({ elementId, x: position.x, y: position.y }));
    await firstValueFrom(this.http.put(url, { positions: rows }));
  }

  async clear(view: string): Promise<void> {
    const url = this.urlOf(view);
    if (!url) return;
    try {
      await firstValueFrom(this.http.delete(url, { context: this.expectNotFound() }));
    } catch (error) {
      // Forgetting what was never saved is already done.
      if (!(error instanceof HttpErrorResponse && error.status === NOT_FOUND)) throw error;
    }
  }

  private urlOf(view: string): string | undefined {
    const root = serviceRootOf(this.runtimeConfiguration, APP_SERVICE_ROOT_KEY);
    return root ? `${root}/model-map-layouts/${encodeURIComponent(view)}` : undefined;
  }

  private expectNotFound(): HttpContext {
    return new HttpContext().set(EXPECTED_ERROR_STATUSES, [NOT_FOUND]);
  }
}
