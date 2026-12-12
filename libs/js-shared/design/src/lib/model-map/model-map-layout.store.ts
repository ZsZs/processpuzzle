import { inject, InjectionToken } from '@angular/core';
import { RestModelMapLayoutStore } from './rest-model-map-layout.store';

export type ModelMapPositions = Readonly<Record<string, { x: number; y: number }>>;

/**
 * Where the user's arrangement of a map is kept. A port, so the place can change without touching the map:
 * the default keeps it on the server, shared by the organization's designers, and a host with no backend
 * can provide {@link LocalStorageModelMapLayoutStore} instead.
 */
export interface ModelMapLayoutStore {
  load(view: string): Promise<ModelMapPositions>;
  save(view: string, positions: ModelMapPositions): Promise<void>;
  clear(view: string): Promise<void>;
}

const KEY_PREFIX = 'pp.model-map.layout.';

/** Browser-local: private to this user and browser, and gone with the browser's storage. */
export class LocalStorageModelMapLayoutStore implements ModelMapLayoutStore {
  async load(view: string): Promise<ModelMapPositions> {
    try {
      const raw = globalThis.localStorage?.getItem(KEY_PREFIX + view);
      return raw ? (JSON.parse(raw) as ModelMapPositions) : {};
    } catch {
      // Unreadable or malformed storage is an arrangement never saved, not a broken map.
      return {};
    }
  }

  async save(view: string, positions: ModelMapPositions): Promise<void> {
    globalThis.localStorage?.setItem(KEY_PREFIX + view, JSON.stringify(positions));
  }

  async clear(view: string): Promise<void> {
    globalThis.localStorage?.removeItem(KEY_PREFIX + view);
  }
}

export const MODEL_MAP_LAYOUT_STORE = new InjectionToken<ModelMapLayoutStore>('MODEL_MAP_LAYOUT_STORE', {
  providedIn: 'root',
  factory: () => inject(RestModelMapLayoutStore),
});
