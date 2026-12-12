import { InjectionToken } from '@angular/core';
import { firstValueFrom, Observable } from 'rxjs';

/**
 * The kinds of element the model map draws. Open-ended — a contributor may name a kind of its own — but the
 * platform's features use these, so the map can give each a colour and a filter toggle.
 */
export const MODEL_ELEMENT_KINDS = {
  entity: 'entity',
  rule: 'rule',
  stateMachine: 'state-machine',
  event: 'event',
  workflow: 'workflow',
  document: 'document',
  widget: 'widget',
} as const;

/** One element of the business model, as a feature describes it to the map. */
export interface ModelReferenceNode {
  readonly kind: string;
  /** Unique within its kind. For an entity this is the definition *code* — what every other feature stores. */
  readonly key: string;
  readonly label: string;
  readonly description?: string;
  /** The id of the definition row, for an "open in designer" link. */
  readonly definitionId?: string;
}

/** The element an edge end names. A kind and a key, not an id: a contributor knows its neighbours only by name. */
export interface ModelReferenceEnd {
  readonly kind: string;
  readonly key: string;
}

/**
 * A dependency between two elements, directed from the one that *names* the other.
 * `relation` says how, in a few words a map can print on the edge (`governs`, `context`, `embeds`).
 */
export interface ModelReferenceEdge {
  readonly from: ModelReferenceEnd;
  readonly to: ModelReferenceEnd;
  readonly relation: string;
}

export interface ModelReferences {
  readonly nodes: readonly ModelReferenceNode[];
  readonly edges: readonly ModelReferenceEdge[];
}

/**
 * How a feature tells the model map what it defines and what those definitions point at.
 *
 * The same shape as base-entity's `ENTITY_TAB_CONTRIBUTORS`, for the same reason: the features must not
 * depend on one another, nor on whatever draws the map. A contributor reports its own elements as nodes and
 * the references they hold as edges — an edge may end at an element another feature owns, since a rule
 * knows the *name* of its context and nothing more. Whoever collects the contributions joins them up.
 */
export interface ModelReferenceContributor {
  references(): Promise<ModelReferences>;
}

export const MODEL_REFERENCE_CONTRIBUTORS = new InjectionToken<ModelReferenceContributor[]>('MODEL_REFERENCE_CONTRIBUTORS');

export function modelElementId(kind: string, key: string): string {
  return `${kind}:${key}`;
}

/**
 * Reads every page of a definition list. The REST services answer one page at a time — or a bare array, or
 * a lone object — and *reject* an empty body, none of which a contributor wants to know about: a model with
 * no rules is a model with no rules, not an error that would blank the whole map.
 */
export async function readAllPages<T>(fetchPage: (page: number) => Observable<unknown>, maxPages = 50): Promise<T[]> {
  const all: T[] = [];
  for (let page = 0; page < maxPages; page++) {
    let response: unknown;
    try {
      response = await firstValueFrom(fetchPage(page));
    } catch {
      break;
    }
    if (Array.isArray(response)) return [...all, ...(response as T[])];
    if (response && typeof response === 'object' && 'content' in response) {
      const paged = response as { content?: T[]; number?: number; totalPages?: number };
      all.push(...(paged.content ?? []));
      if ((paged.number ?? page) + 1 >= (paged.totalPages ?? 1)) break;
    } else {
      if (response) all.push(response as T);
      break;
    }
  }
  return all;
}
