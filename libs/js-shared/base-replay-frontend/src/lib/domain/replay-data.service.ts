import { inject, Injectable, InjectionToken, Injector, Provider, runInInjectionContext } from '@angular/core';
import { DynamicEntityService } from '@processpuzzle/base-entity';
import { catchError, EMPTY, expand, forkJoin, from, isObservable, map, Observable, of, reduce, throwError } from 'rxjs';
import { ActorMapping, EntitySource, EventMapping, FeatureMapping, mapActors, mapEvents, mapFeatures, mapSeries, resolveQuery, SeriesMapping } from './entity-mapping';
import { ReplayFrameInput, ReplaySceneInput } from './scene.types';

/** The widget's data settings that the loaders read: which frame, which scope, and where the objects are. */
export interface ReplayDataRequest {
  /** The value that replaces `{scope}` in the sources' queries. */
  scope?: string;
  frame: 'geo' | 'planar';
  actorSource?: ActorMapping;
  featureSource?: FeatureMapping;
  seriesSource?: SeriesMapping;
  eventSource?: EventMapping;
  /** Collections a container bound to the widget; they are used instead of querying their source. */
  actors?: readonly unknown[];
  features?: readonly unknown[];
  series?: readonly unknown[];
  events?: readonly unknown[];
}

/**
 * A scene builder for a domain whose shape the plain mapping cannot express — a start line made of two marks, a
 * course derived from a rule. An application registers one under a name with {@link provideReplaySceneLoader}, and a
 * widget selects it by that name in its `loader` prop. It gets the request, so it can still use the widget's scope.
 */
export interface ReplaySceneLoader {
  readonly name: string;
  load(request: ReplayDataRequest): Observable<ReplaySceneInput> | Promise<ReplaySceneInput>;
}

export const REPLAY_SCENE_LOADERS = new InjectionToken<ReplaySceneLoader[]>('REPLAY_SCENE_LOADERS');

export function provideReplaySceneLoader(loader: ReplaySceneLoader): Provider {
  return { provide: REPLAY_SCENE_LOADERS, useValue: loader, multi: true };
}

/** The loader name that reads base-entity objects through the mapping props. */
export const ENTITIES_LOADER = 'entities';
export const PAGE_SIZE = 200;
/** What `BaseEntityRestService` throws for an empty result set; for a replay that is just "no objects". */
const NO_CONTENT = 'The query returned no content.';

interface PagedResponse {
  content: unknown[];
  number?: number;
  totalPages?: number;
}

function isPaged(response: unknown): response is PagedResponse {
  return !!response && typeof response === 'object' && Array.isArray((response as PagedResponse).content);
}

/** The objects of one answer: a page's content, a bare array, or a single object. */
function rowsOf(response: unknown): unknown[] {
  if (isPaged(response)) return response.content;
  return Array.isArray(response) ? response : [response];
}

/** The page after `response`, when the server says there is one; EMPTY ends the chain. */
function nextPage(response: unknown, page: (n: number) => Observable<unknown>): Observable<unknown> {
  if (!isPaged(response)) return EMPTY;
  const current = response.number ?? 0;
  return (response.totalPages ?? 1) > current + 1 ? page(current + 1) : EMPTY;
}

/**
 * Builds a scene's input from base-entity objects.
 *
 * Each of the four sources (actors, features, series, events) comes from a bound collection if the container gave
 * one, else from a query of its `entity` with its RSQL `query` (`{scope}` substituted), else it is empty. A source
 * that is not configured is simply absent; one that is configured but fails fails the whole load, so a replay never
 * shows half a race as if it were all of it.
 */
@Injectable({ providedIn: 'root' })
export class ReplayDataService {
  private readonly injector = inject(Injector);
  private readonly loaders = inject(REPLAY_SCENE_LOADERS, { optional: true }) ?? [];
  private readonly services = new Map<string, DynamicEntityService>();

  load(loaderName: string | undefined, request: ReplayDataRequest): Observable<ReplaySceneInput> {
    const name = loaderName || ENTITIES_LOADER;
    if (name === ENTITIES_LOADER) return this.loadEntities(request);
    const loader = this.loaders.find((l) => l.name === name);
    if (!loader) return throwError(() => new Error(`No replay scene loader is registered as '${name}'.`));
    const result = loader.load(request);
    return isObservable(result) ? result : from(result);
  }

  private loadEntities(request: ReplayDataRequest): Observable<ReplaySceneInput> {
    const frame: ReplayFrameInput = { kind: request.frame };
    return forkJoin({
      actors: this.rows(request.actors, request.actorSource, request.scope),
      features: this.rows(request.features, request.featureSource, request.scope),
      series: this.rows(request.series, request.seriesSource, request.scope),
      events: this.rows(request.events, request.eventSource, request.scope),
    }).pipe(
      map(({ actors, features, series, events }) => ({
        frame,
        actors: mapActors(actors, request.actorSource),
        features: mapFeatures(features, request.featureSource),
        series: mapSeries(series, request.seriesSource),
        events: mapEvents(events, request.eventSource),
      })),
    );
  }

  private rows(bound: readonly unknown[] | undefined, source: EntitySource | undefined, scope: string | undefined): Observable<readonly unknown[]> {
    if (Array.isArray(bound)) return of(bound);
    if (!source?.entity) return of([]);
    // A scoped query with no scope yet (the binding has not resolved) would read every object of the type: wait.
    if (source.query?.includes('{scope}') && !resolveQuery(source.query, scope)) return of([]);
    return this.readAll(source.entity, resolveQuery(source.query, scope));
  }

  /** Every page of the objects, one after the other. */
  private readAll(entity: string, query: string | undefined): Observable<unknown[]> {
    const service = this.serviceFor(entity);
    const page = (n: number) => service.findByQuery({ query, page: n, pageSize: PAGE_SIZE });
    return page(0).pipe(
      expand((response) => nextPage(response, page)),
      map(rowsOf),
      reduce((all, rows) => all.concat(rows), [] as unknown[]),
      catchError((error: unknown) => (error instanceof Error && error.message === NO_CONTENT ? of([]) : throwError(() => error))),
    );
  }

  private serviceFor(entity: string): DynamicEntityService {
    let service = this.services.get(entity);
    if (!service) {
      service = runInInjectionContext(this.injector, () => new DynamicEntityService(entity));
      this.services.set(entity, service);
    }
    return service;
  }
}
