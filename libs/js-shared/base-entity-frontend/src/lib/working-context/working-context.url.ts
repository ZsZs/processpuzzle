import { ActivatedRouteSnapshot } from '@angular/router';

/** The URL segment every context route starts with: `ctx/<name>/<id>/...`. */
export const WORKING_CONTEXT_SEGMENT = 'ctx';
/** Route data naming the context a route belongs to. Read from the route's own config, never inherited. */
export const WORKING_CONTEXT_ROUTE_DATA_KEY = 'workingContext';
export const WORKING_CONTEXT_ID_PARAM = 'contextId';
/** The id of an aggregate's own route (`<aggregate>/:entityId`), which is where a context object's context level sits. */
export const AGGREGATE_ID_PARAM = 'entityId';
/** What an aggregate's id is while no context object is known — see {@link UNKNOWN_CONTEXT_OBJECT_ID}'s guard. */
export const UNKNOWN_CONTEXT_OBJECT_ID = 'unknown';
/**
 * Route data on a route with `unknown` placeholders: the context each placeholder parameter names, by parameter, e.g.
 * `{ contextObject1: 'race', contextObject3: 'lap' }` for `race/unknown/lap/unknown/analyse`.
 */
export const CONTEXT_OBJECTS_ROUTE_DATA_KEY = 'contextObjects';

/** A route that names the working context its id segment selects. */
export interface WorkingContextRoute {
  name: string;
  /** The route parameter holding the context's entity id. */
  idParam: string;
  /** True for an aggregate's own `:entityId` route (a **context object**), false for an application's `ctx/<name>/:contextId`. */
  aggregate: boolean;
}

/**
 * The context a route declares itself as the id segment of, from its own config — never inherited. Either an
 * application's `ctx/<name>/:contextId`, or an aggregate's `<aggregate>/:entityId` carrying the context's name as route data.
 */
export function workingContextOfRoute(snapshot: ActivatedRouteSnapshot): WorkingContextRoute | undefined {
  const name = snapshot.routeConfig?.data?.[WORKING_CONTEXT_ROUTE_DATA_KEY];
  const path = snapshot.routeConfig?.path ?? '';
  if (typeof name !== 'string') return undefined;
  if (path.includes(':' + WORKING_CONTEXT_ID_PARAM)) return { name, idParam: WORKING_CONTEXT_ID_PARAM, aggregate: false };
  if (path === ':' + AGGREGATE_ID_PARAM) return { name, idParam: AGGREGATE_ID_PARAM, aggregate: true };
  return undefined;
}

/** One context the URL walks through. `id` is undefined on the empty-state branch — a context view opened without one. */
export interface WorkingContextRouteLevel {
  name: string;
  /** True for a context object: the id segment of an aggregate's own URL, not an application's `ctx/<name>/<id>`. */
  aggregate: boolean;
  id: string | undefined;
  /** The URL up to and including this level's `ctx/<name>[/<id>]` segments. */
  url: string;
  /** The URL before this level's `ctx` segment, which a sibling context URL is built on. */
  baseUrl: string;
  /** What follows this level in the current URL — the view inside the context, with a leading `/`, or `''`. */
  rest: string;
}

/**
 * The contexts the URL walks through, outermost first. Read from the route configs the snapshot passes, so a
 * refresh and a deep link describe the same contexts as a selection does.
 */
export function readWorkingContextLevels(snapshot: ActivatedRouteSnapshot | null): WorkingContextRouteLevel[] {
  const snapshots: ActivatedRouteSnapshot[] = [];
  for (let current = snapshot; current; current = current.parent) snapshots.unshift(current);

  const levels: WorkingContextRouteLevel[] = [];
  let url = '';
  for (const current of snapshots) {
    const baseUrl = url;
    url += (current.url ?? []).map((segment) => '/' + segment.path).join('');
    levels.push(...contextObjectLevels(current, baseUrl));
    const aggregateRoute = workingContextOfRoute(current);
    if (aggregateRoute?.aggregate) {
      levels.push({ name: aggregateRoute.name, aggregate: true, id: current.params[AGGREGATE_ID_PARAM] as string, url, baseUrl, rest: '' });
      continue;
    }
    const name = current.routeConfig?.data?.[WORKING_CONTEXT_ROUTE_DATA_KEY];
    if (typeof name !== 'string' || !current.routeConfig?.path?.startsWith(WORKING_CONTEXT_SEGMENT + '/')) continue;

    const declaresId = current.routeConfig.path.includes(':' + WORKING_CONTEXT_ID_PARAM);
    levels.push({ name, aggregate: false, id: declaresId ? (current.params[WORKING_CONTEXT_ID_PARAM] as string) : undefined, url, baseUrl, rest: '' });
  }
  for (const level of levels) level.rest = url.slice(level.url.length);
  return levels;
}

/**
 * The current URL with one context's id replaced: everything else (the view below it, the query) is kept as it is. Deeper
 * context objects of the same URL go back to {@link UNKNOWN_CONTEXT_OBJECT_ID}, since they belonged to the object being left.
 * `undefined` when the level has no id in the URL (an empty state, or a level the URL does not carry), so the caller falls back.
 */
export function switchContextInUrl(
  currentUrl: string,
  levels: readonly WorkingContextRouteLevel[],
  name: string,
  id: string,
): string | undefined {
  const index = levels.findIndex((level) => level.name === name && level.id !== undefined);
  if (index < 0) return undefined;
  const level = levels[index];
  const oldSegment = '/' + encodeURIComponent(level.id as string);
  if (!level.url.endsWith(oldSegment) || !currentUrl.startsWith(level.url)) return undefined;

  let tail = currentUrl.slice(level.url.length);
  for (const deeper of levels.slice(index + 1)) {
    if (!deeper.aggregate || deeper.id === undefined) continue;
    const segment = '/' + escapeRegExp(encodeURIComponent(deeper.id));
    tail = tail.replace(new RegExp(segment + '(?=[/?#]|$)'), '/' + UNKNOWN_CONTEXT_OBJECT_ID);
  }
  return level.url.slice(0, -oldSegment.length) + '/' + encodeURIComponent(id) + tail;
}

/**
 * The context objects a route names by its placeholder parameters, read from the URL it matched. A placeholder still
 * `unknown` names none. `before` is the URL before the route, so each level's URL ends at its own id segment.
 */
export function contextObjectLevels(snapshot: ActivatedRouteSnapshot, before: string): WorkingContextRouteLevel[] {
  const objects = snapshot.routeConfig?.data?.[CONTEXT_OBJECTS_ROUTE_DATA_KEY] as Record<string, string> | undefined;
  if (!objects) return [];
  const segments = snapshot.url ?? [];
  const configSegments = (snapshot.routeConfig?.path ?? '').split('/');
  const urlUpTo = (end: number) => segments.slice(0, end).map((segment) => '/' + segment.path).join('');
  const levels: WorkingContextRouteLevel[] = [];
  for (const [param, name] of Object.entries(objects)) {
    const id = snapshot.params[param];
    const at = configSegments.indexOf(':' + param);
    if (typeof id !== 'string' || id === UNKNOWN_CONTEXT_OBJECT_ID || at < 1 || segments.length <= at) continue;
    // The segment before the placeholder is the context's own name, so the level's base URL stops before it.
    levels.push({ name, aggregate: true, id, url: before + urlUpTo(at + 1), baseUrl: before + urlUpTo(at - 1), rest: '' });
  }
  return levels;
}

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}
