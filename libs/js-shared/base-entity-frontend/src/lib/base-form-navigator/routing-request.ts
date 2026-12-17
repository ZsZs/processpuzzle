import { UNKNOWN_CONTEXT_OBJECT_ID } from '../working-context/working-context.url';

/**
 * A navigation that needs context objects first, e.g. `race/unknown/lap/unknown/participant/list`: a race is
 * required, then a lap. The request keeps the URL asked for and the ids chosen so far, so the navigation can
 * continue after each choice.
 *
 * Pure: no router, no signals. The navigator store holds one and drives the navigation.
 */
export interface RoutingRequest {
  /** Path segments of the URL asked for, `unknown` where a context object is still needed. */
  readonly segments: readonly string[];
  /** The id chosen for each replaced segment, by segment index. */
  readonly chosen: ReadonlyArray<{ index: number; id: string }>;
}

/** The URL path without query or fragment, as segments; empty segments are dropped. */
export function segmentsOf(url: string): string[] {
  return url.split(/[?#]/)[0].split('/').filter((segment) => segment.length > 0);
}

/** The absolute URL of a list of segments. */
export function urlOf(segments: readonly string[]): string {
  return '/' + segments.join('/');
}

/** A request for `url`, or `undefined` when the URL names no context object to choose. */
export function requestFor(url: string): RoutingRequest | undefined {
  const segments = segmentsOf(url);
  if (!segments.includes(UNKNOWN_CONTEXT_OBJECT_ID)) return undefined;
  return { segments, chosen: [] };
}

/** Index of the first `unknown` segment still without a chosen id, or `-1` when all are chosen. */
export function openIndex(request: RoutingRequest): number {
  return request.segments.findIndex(
    (segment, index) => segment === UNKNOWN_CONTEXT_OBJECT_ID && !request.chosen.some((choice) => choice.index === index),
  );
}

/** Whether every context object is chosen, so {@link targetUrl} is the URL to navigate to. */
export function isComplete(request: RoutingRequest): boolean {
  return openIndex(request) < 0;
}

/** The entity segment of the open context object's list, e.g. `race` for `race/unknown/...`; `undefined` when none is open. */
export function openEntitySegment(request: RoutingRequest): string | undefined {
  const index = openIndex(request);
  return index > 0 ? request.segments[index - 1] : undefined;
}

/** The segments with every chosen id put in its place. */
function resolvedSegments(request: RoutingRequest): string[] {
  const segments = [...request.segments];
  for (const { index, id } of request.chosen) segments[index] = encodeURIComponent(id);
  return segments;
}

/**
 * The list that offers the open context object: the entity before its `unknown` segment, with its `list` page.
 * `race/unknown/...` offers `race/list`; `race/R-1/lap/unknown/...` offers `race/R-1/lap/list`.
 */
export function openListUrl(request: RoutingRequest): string | undefined {
  const index = openIndex(request);
  if (index < 0) return undefined;
  return urlOf([...resolvedSegments(request).slice(0, index), 'list']);
}

/** The URL asked for, with every chosen id in place. Still contains `unknown` while a choice is open. */
export function targetUrl(request: RoutingRequest): string {
  return urlOf(resolvedSegments(request));
}

/**
 * Records `id` as the object of the open `unknown` segment and returns the updated request. Choosing once the
 * request is complete returns it unchanged.
 */
export function choose(request: RoutingRequest, id: string): RoutingRequest {
  const index = openIndex(request);
  if (index < 0) return request;
  return { segments: request.segments, chosen: [...request.chosen, { index, id }] };
}

/**
 * Whether a navigation to `url` stays in the chain of the request: anything under the entity the request starts
 * from — its list, its create-new and details pages, and the objects and lists the chain leads to. Anything else
 * leaves the chain.
 */
export function staysInChain(request: RoutingRequest, url: string): boolean {
  const root = urlOf(request.segments.slice(0, request.segments.indexOf(UNKNOWN_CONTEXT_OBJECT_ID)));
  const path = urlOf(segmentsOf(url));
  return path === root || path.startsWith(root + '/');
}

/** The context objects chosen so far, outermost first: the entity segment before each chosen id, and the URL of its object. */
export function chosenContexts(request: RoutingRequest): Array<{ name: string; id: string; url: string }> {
  const segments = resolvedSegments(request);
  return [...request.chosen].sort((left, right) => left.index - right.index).map(({ index, id }) => ({ name: request.segments[index - 1], id, url: urlOf(segments.slice(0, index + 1)) }));
}

/** Whether `url` is the last chosen object of the request or anything below it — where a finished request stays alive. */
export function staysUnderChosen(request: RoutingRequest, url: string): boolean {
  const last = chosenContexts(request).at(-1);
  if (!last) return false;
  const path = urlOf(segmentsOf(url));
  return path === last.url || path.startsWith(last.url + '/');
}

/**
 * The request a refreshed page restores from its route. A route that filters by a context (`race/:race/registration/list`
 * with the context `race`) names its context object in the URL, so the request it came from is the same route with that
 * object's segment open again and its id chosen. `undefined` when the segment before the parameter is not the context.
 */
export function restoredRequest(templateSegments: string[], contextName: string, id: string): RoutingRequest | undefined {
  const index = templateSegments.indexOf(`:${contextName}`);
  if (index < 1 || templateSegments[index - 1] !== contextName || id === UNKNOWN_CONTEXT_OBJECT_ID) return undefined;
  const segments = templateSegments.map((segment, position) => (position === index ? UNKNOWN_CONTEXT_OBJECT_ID : segment));
  return { segments, chosen: [{ index, id }] };
}

/**
 * Whether `url` is the create form of the entity the finished request's list shows (`registration/new/details` for a
 * request ending `registration/list`). The form is where the user adds an object to the context, so it keeps the request.
 */
export function createsEntityOf(request: RoutingRequest, url: string): boolean {
  const target = segmentsOf(targetUrl(request));
  const entity = target[target.length - 2];
  const path = segmentsOf(url);
  const index = path.indexOf(entity);
  return entity !== undefined && index >= 0 && path[index + 1] === 'new';
}
