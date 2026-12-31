import { patchState, signalStore, signalStoreFeature, withHooks, withMethods, withProps, withState } from '@ngrx/signals';
import { inject } from '@angular/core';
import { ActivatedRoute, ActivatedRouteSnapshot, NavigationEnd, NavigationSkipped, Router } from '@angular/router';
import { BaseUrlSegments } from './base-url-segments';
import { NavigatorCommand, type NavigationPayload } from './navigation-payload';
import { EntityRouteRegistry } from './entity-route.registry';
import { withDevtools } from '@angular-architects/ngrx-toolkit';
import { type EmbeddedBreadcrumbLevel, readEmbeddedBreadcrumb } from '../base-entity-embedded/embedded-route-context';
import { choose, isComplete, isOtherList, openListUrl, reopen, requestFor, restoredRequest, segmentsOf, staysInRequest, targetUrl, type RoutingRequest } from './routing-request';
import { FILTER_BY_CONTEXT_ROUTE_DATA_KEY } from '../base-entity-screens/entity-screen-route-data';
import { UNKNOWN_CONTEXT_OBJECT_ID, WORKING_CONTEXT_SEGMENT } from '../working-context/working-context.url';

export enum RouteSegments {
  LIST_ROUTE = 'LIST_ROUTE',
  DETAILS_ROUTE = 'DETAILS_ROUTE',
  /**
   * One of an entity's extra tabs (see `EntityTabDescriptor`) — `<entity>/<id>/content` and the like.
   * Which segments count is registered by {@link BaseEntityTabsComponent}, because the store has no
   * descriptors of its own: a URL tail is only a tab if some entity on screen declared it as one, and an
   * unregistered tail stays `undefined` exactly as before.
   */
  ENTITY_TAB_ROUTE = 'ENTITY_TAB_ROUTE',
}

const ROOT_PAYLOAD_KEY = '';
const ROUTING_REQUEST_STORAGE_KEY = 'pp.baseFormNavigator.routingRequest';
/** The page the stored request was last seen on, which tells a refresh from a URL typed into the same browser tab. */
const ROUTING_REQUEST_URL_STORAGE_KEY = 'pp.baseFormNavigator.routingRequestUrl';

export interface NavigationState {
  activeRouteSegment: RouteSegments | undefined;
  /**
   * The extra tab the current URL ends in, when {@link activeRouteSegment} is `ENTITY_TAB_ROUTE`. Which
   * tab is open cannot be read off the enum, since every extra tab shares that one value.
   */
  activeTabSegment: string | undefined;
  /** Extra tab segments the entities currently on screen declare. See {@link RouteSegments.ENTITY_TAB_ROUTE}. */
  tabSegments: string[];
  /**
   * The entities the current URL walks through, outermost first — what the status bar renders as a
   * breadcrumb. Derived from the route, never remembered, so a deep link and a refresh describe the same
   * hierarchy as a drill-down.
   */
  breadcrumb: EmbeddedBreadcrumbLevel[];
  entityName: string;
  navigationError?: string;
  navigateTo: string;
  responsePayloads: Map<string, NavigationPayload>;
  requestPayloads: Map<string, NavigationPayload>;
  returnTo: string;
  /** Previous return targets retained across nested navigator screens. */
  returnToStack: string[];
  /** The values each form left for a round trip, keyed by the entity of the form that left them: each takes its own. */
  formSnapshots: Record<string, Record<string, unknown>>;
  /** Set when a picker sends the user to a list to choose from, until the router navigates on its own. */
  roundTripOpen: boolean;
  /**
   * The most recently requested context-object navigation (see {@link RoutingRequest}), retained across navigation
   * and refresh until another request replaces it or it is explicitly cleared.
   */
  routingRequest: RoutingRequest | undefined;
}

const INITIAL_NAVIGATION_STATE: NavigationState = {
  activeRouteSegment: RouteSegments.LIST_ROUTE,
  activeTabSegment: undefined,
  tabSegments: [],
  breadcrumb: [],
  entityName: '',
  navigationError: undefined,
  navigateTo: '',
  responsePayloads: new Map<string, NavigationPayload>(),
  requestPayloads: new Map<string, NavigationPayload>(),
  returnTo: '',
  returnToStack: [],
  formSnapshots: {},
  roundTripOpen: false,
  routingRequest: undefined,
};

export function snakeCaseName(entityName: string) {
  return entityName
    .replace(/\s+/g, '') // strip whitespace
    .replace(/([A-Z])(?=[A-Z][a-z])/g, '$1-') // "ITVariant" -> "IT-Variant"
    .replace(/([a-z\d])([A-Z])/g, '$1-$2') // "DeviceType" -> "Device-Type"
    .toLowerCase();
}

function payloadKey(payload: NavigationPayload): string {
  return payload.attrName ?? ROOT_PAYLOAD_KEY;
}

function clonePayloads(source: Map<string, NavigationPayload>): Map<string, NavigationPayload> {
  return new Map<string, NavigationPayload>(source);
}

function setLast(target: Map<string, NavigationPayload>, key: string, payload: NavigationPayload): void {
  target.delete(key);
  target.set(key, payload);
}

function levelUpUrl(currentUrl: string): string {
  return currentUrl.substring(0, currentUrl.lastIndexOf('/'));
}

/** The URL without its query string and fragment: a page-addressing `?doc=…` must not hide the last segment. */
function pathOf(url: string): string {
  return url.split(/[?#]/)[0];
}

/**
 * Whether the URL's last segment is exactly `segment`, anchored on the preceding `/`.
 *
 * Unanchored — a bare `endsWith('list')` — any path whose *letters* happen to end that way read as the
 * list form: a previewed application's own `…/preview/order-list` classified as `LIST_ROUTE`, which put
 * the hosting entity's toolbar on the Preview tab.
 */
function endsWithSegment(url: string, segment: string): boolean {
  return url.endsWith('/' + segment);
}

/**
 * The registered tab segment the URL sits on **or below**, innermost first.
 *
 * Below, and not only at the end, because a tab may be a *container*: the Preview tab hosts the previewed
 * application's own screens, so `…/preview/order-list` is still the Preview tab. Read only at the end, such
 * a URL classified as nothing at all — which lit the List link up while the Preview tab was on display.
 */
function findTabSegment(url: string, tabSegments: string[]): string | undefined {
  const segments = url.split('/');
  for (let index = segments.length - 1; index > 0; index--) {
    if (tabSegments.includes(segments[index])) return segments[index];
  }
  return undefined;
}

/**
 * The prefix a tab URL is built on: everything before the entity's own `<entity>/<id>/<segment>` triple,
 * wherever that sits.
 *
 * Counting three levels back from the end is only right while the tab is a leaf. A container tab's URL
 * continues past it, and the count then leaves part of the previewed application's path in the prefix —
 * which is how the tab bar's List and Details links came to navigate to `/app-definition/demo/app-definition/demo/details`.
 */
function baseUrlOfTabRoute(currentUrl: string, tabSegment: string | undefined): string {
  const segments = currentUrl.split('/');
  const tabIndex = tabSegment ? segments.lastIndexOf(tabSegment) : -1;
  // Shorter than `<base>/<entity>/<id>/<segment>`: the entity's screens are at the root and there is no prefix.
  return tabIndex < 3 ? '' : segments.slice(0, tabIndex - 2).join('/');
}

function lastKeyOf(target: Map<string, NavigationPayload>): string | undefined {
  let last: string | undefined;
  for (const key of target.keys()) last = key;
  return last;
}

function readStoredRoutingRequest(): RoutingRequest | undefined {
  try {
    const stored = sessionStorage.getItem(ROUTING_REQUEST_STORAGE_KEY);
    if (!stored) return undefined;
    const candidate: unknown = JSON.parse(stored);
    if (!isRoutingRequest(candidate)) {
      sessionStorage.removeItem(ROUTING_REQUEST_STORAGE_KEY);
      return undefined;
    }
    return candidate;
  } catch {
    return undefined;
  }
}

function isRoutingRequest(value: unknown): value is RoutingRequest {
  if (!value || typeof value !== 'object') return false;
  const candidate = value as { segments?: unknown; chosen?: unknown };
  const segments = candidate.segments;
  const chosen = candidate.chosen;
  if (!Array.isArray(segments) || !segments.every((segment) => typeof segment === 'string')) return false;
  if (!segments.includes(UNKNOWN_CONTEXT_OBJECT_ID) || !Array.isArray(chosen)) return false;

  const chosenIndices = new Set<number>();
  return chosen.every((choice: unknown) => {
    if (!choice || typeof choice !== 'object') return false;
    const { index, id } = choice as { index?: unknown; id?: unknown };
    if (typeof index !== 'number' || !Number.isInteger(index) || index < 1 || index >= segments.length) return false;
    if (segments[index] !== UNKNOWN_CONTEXT_OBJECT_ID || typeof id !== 'string' || chosenIndices.has(index)) return false;
    chosenIndices.add(index);
    return true;
  });
}

function storeRoutingRequest(request: RoutingRequest | undefined): void {
  try {
    if (request) sessionStorage.setItem(ROUTING_REQUEST_STORAGE_KEY, JSON.stringify(request));
    else sessionStorage.removeItem(ROUTING_REQUEST_STORAGE_KEY);
  } catch {
    // Storage can be unavailable in server-rendered or restricted browser contexts.
  }
}

function readRoutingRequestUrl(): string | undefined {
  try {
    return sessionStorage.getItem(ROUTING_REQUEST_URL_STORAGE_KEY) ?? undefined;
  } catch {
    return undefined;
  }
}

function storeRoutingRequestUrl(url: string | undefined): void {
  try {
    if (url === undefined) sessionStorage.removeItem(ROUTING_REQUEST_URL_STORAGE_KEY);
    else sessionStorage.setItem(ROUTING_REQUEST_URL_STORAGE_KEY, url);
  } catch {
    // Storage can be unavailable in server-rendered or restricted browser contexts.
  }
}

export const BaseFormNavigatorSingletonStore = signalStore(
  { providedIn: 'root' },
  withState<NavigationState>(INITIAL_NAVIGATION_STATE),
  withDevtools('Base Form Navigator'),
  withMethods((store, router = inject(Router), route = inject(ActivatedRoute), entityRouteRegistry = inject(EntityRouteRegistry)) => {
    let pendingNavigatorUrl: string | undefined;
    let routerEventsSubscription: { unsubscribe(): void } | undefined;

    function clearPayloadStacks(): void {
      patchState(store, {
        requestPayloads: new Map<string, NavigationPayload>(),
        responsePayloads: new Map<string, NavigationPayload>(),
        returnToStack: [],
        formSnapshots: {},
        roundTripOpen: false,
      });
    }

    /**
     * A picker sends the user to a list to choose from. Until the router navigates on its own, the form being left keeps
     * its values (see {@link keepFormSnapshot}) and does not ask: the list is a round trip, not a departure.
     */
    function beginRoundTrip(): void {
      patchState(store, { roundTripOpen: true });
    }

    /** Whether a round trip to a list to choose from is under way (see {@link beginRoundTrip}). */
    function hasRoundTrip(): boolean {
      return store.roundTripOpen();
    }

    /**
     * Keeps the values of the form of `owner` (its entity name) while it is left during a round trip. Each form keeps its
     * own, so a form never takes the values of another form on the same page, even one it contains.
     */
    function keepFormSnapshot(owner: string, values: Record<string, unknown>): void {
      patchState(store, { formSnapshots: { ...store.formSnapshots(), [owner]: values } });
    }

    /**
     * The values {@link keepFormSnapshot} kept for `owner`, once. Taking the last of them ends the round trip.
     */
    function popFormSnapshot(owner: string): Record<string, unknown> | undefined {
      const snapshots = store.formSnapshots();
      const values = snapshots[owner];
      if (values === undefined) return undefined;
      const remaining = { ...snapshots };
      delete remaining[owner];
      const stillOpen = Object.keys(remaining).length > 0 && store.roundTripOpen();
      patchState(store, { formSnapshots: remaining, roundTripOpen: stillOpen });
      return values;
    }

    /** Re-derives everything that is read off the URL: which form is open, and the breadcrumb to it. */
    function determineActiveRouteSegment(): void {
      const currentUrl = determineCurrentUrl();
      const tabSegment = findTabSegment(currentUrl, store.tabSegments());
      // A list or details form the URL *ends* on wins over a tab it merely passes through: those two are the
      // innermost screen wherever they appear, including inside a container tab.
      if (endsWithSegment(currentUrl, BaseUrlSegments.ListForm)) {
        patchState(store, { activeRouteSegment: RouteSegments.LIST_ROUTE, activeTabSegment: undefined });
      } else if (endsWithSegment(currentUrl, BaseUrlSegments.DetailsForm)) {
        patchState(store, { activeRouteSegment: RouteSegments.DETAILS_ROUTE, activeTabSegment: undefined });
      } else if (tabSegment) {
        patchState(store, { activeRouteSegment: RouteSegments.ENTITY_TAB_ROUTE, activeTabSegment: tabSegment });
      } else {
        patchState(store, { activeRouteSegment: undefined, activeTabSegment: undefined });
      }
      patchState(store, { breadcrumb: readEmbeddedBreadcrumb(deepestActivatedRoute()) });
    }

    /**
     * Extra tab segments to recognize from here on, added to whatever is already registered — several
     * entities can be on screen at once (an embedded child below its owner), and the outer one's tabs must
     * not disappear when the inner one registers none.
     */
    function registerTabSegments(segments: string[]): void {
      const known = store.tabSegments();
      const merged = segments.filter((segment) => !known.includes(segment));
      if (merged.length === 0) return;
      patchState(store, { tabSegments: known.concat(merged) });
      // The URL may already be on one of the segments just registered — a reload straight onto
      // `<entity>/<id>/content` classifies before any tab is known, and would otherwise stay `undefined`.
      determineActiveRouteSegment();
    }

    function deepestActivatedRoute(): ActivatedRouteSnapshot {
      let snapshot = router.routerState.snapshot.root;
      while (snapshot.firstChild) snapshot = snapshot.firstChild;
      return snapshot;
    }

    /**
     * The prefix a `<entity>/...` URL is built on.
     *
     * Taken from the breadcrumb when the entity is one the current URL walks through — which is what keeps
     * the answer right at any depth, where counting segments up from the end is not: from an embedded
     * child's form, the owner's list is not three levels up. Falls back to that count for an entity the
     * URL says nothing about.
     */
    function determineBaseUrl(entityName?: string): string {
      determineActiveRouteSegment();
      // Innermost first: a child that nests inside itself appears once per level.
      const level = [...store.breadcrumb()].reverse().find((candidate) => candidate.entityName === entityName);
      if (level) return level.baseUrl;

      const currentUrl = determineCurrentUrl();
      // An extra tab's URL has the details route's shape — `<base>/<entity>/<id>/<segment>` — but it does
      // not have to *end* there: a container tab carries the screens it hosts below it. So the triple is
      // located rather than counted back from the end.
      if (store.activeRouteSegment() === RouteSegments.ENTITY_TAB_ROUTE) return baseUrlOfTabRoute(currentUrl, store.activeTabSegment());
      // The details form is always the end of its URL, so counting back over its own three levels holds.
      // Reading it as the two-level list shape would leave one segment of the entity's own path in the
      // prefix, and every URL built on it would be wrong.
      return store.activeRouteSegment() === RouteSegments.DETAILS_ROUTE ? levelUpUrl(levelUpUrl(levelUpUrl(currentUrl))) : levelUpUrl(levelUpUrl(currentUrl));
    }

    /**
     * Whether the screen currently on display is **this entity's own**.
     *
     * This is a singleton: `activeRouteSegment` names the *innermost* screen in the URL, which is the right
     * answer for the tab bar and toolbar of the entity that screen belongs to and the wrong one for every
     * other entity rendered on the same page. They diverge as soon as one entity's screens are mounted below
     * another's — the designer's Preview tab, where a previewed application's list lives at
     * `…/app-definition/<id>/preview/order-list/order/list`: the hosting `App Definition` read `LIST_ROUTE`
     * and lit its own List link up and showed its own list toolbar over somebody else's list.
     *
     * The innermost breadcrumb level answers it, since a level exists exactly where a route owns an entity's
     * URL segment. A URL that names no entity at all counts as this one's, so a host that renders entity
     * screens without declaring `entityName` on the route keeps today's behaviour rather than losing its
     * toolbar.
     */
    function showsScreenOf(entityName: string): boolean {
      const breadcrumb = store.breadcrumb();
      const innermost = breadcrumb[breadcrumb.length - 1];
      return !innermost || innermost.entityName === entityName;
    }

    function determineCurrentUrl(): string {
      return pathOf(Reflect.get(route, '_routerState').snapshot.url);
    }

    /**
     * Whether `navigationEnd` is the navigation this store asked for.
     *
     * Compared as parsed trees rather than as strings, because the two sides are written in different URL
     * spaces. This store builds its targets from the router *configuration* — `EntityRouteRegistry` walks
     * `router.config` — which carries no decoration. Angular reports `NavigationEnd.url` through the
     * application's `UrlSerializer`, which an application may have replaced with one that adds some:
     * `provideLocaleRouting` prefixes the active language, so every reported URL reads `/en/…`.
     *
     * String-comparing those never matches, and the miss is silent rather than loud — the caller reads a
     * `false` as "some navigation I did not initiate" and clears the payload stacks. That is what breaks a
     * select round-trip: the form navigates to the target's list, the payload carrying *which control
     * asked* is dropped on the way, and picking a row returns to a form with nothing selected.
     *
     * `router.parseUrl` runs the application's serializer, undoing whatever it added, and
     * `UrlTree.toString()` re-serializes with Angular's default — so both sides land in one canonical,
     * undecorated form and this store never has to know which serializer is installed.
     */
    function isPendingNavigatorUrl(urls: string[]): boolean {
      if (!pendingNavigatorUrl) {
        return false;
      }

      const canonicalPendingUrl = canonicalUrl(pendingNavigatorUrl);
      return urls.some((url) => canonicalUrl(url) === canonicalPendingUrl);
    }

    /** The URL as the router itself reads it, stripped of anything the application's serializer adds. */
    function canonicalUrl(url: string): string {
      return router.parseUrl(url).toString();
    }

    /** Whether a picker-created form is returning to the list that launched it. */
    function isPickerListUrl(url: string | undefined, entityName: string): boolean {
      if (!url || !entityName || !store.roundTripOpen()) return false;
      const listUrl = `${determineBaseUrl(entityName)}/${snakeCaseName(entityName)}/${BaseUrlSegments.ListForm}`;
      return pathOf(canonicalUrl(url)) === pathOf(canonicalUrl(listUrl));
    }

    /**
     * Starts a routing request when `url` names a context object to choose, and opens the list that offers the first
     * one. Returns `false`, doing nothing, for a URL that needs no context.
     */
    async function startRoutingRequest(url: string): Promise<boolean> {
      const listUrl = beginRoutingRequest(url);
      if (listUrl === undefined) return false;
      await navigate(listUrl);
      return true;
    }

    /**
     * Records the routing request for `url` and returns the list that offers its first object, without navigating: a
     * guard redirects there. `undefined`, with nothing recorded, for a URL that needs no context object.
     */
    function beginRoutingRequest(url: string): string | undefined {
      const request = requestFor(canonicalUrl(url));
      if (!request) return undefined;
      patchState(store, { routingRequest: request });
      storeRoutingRequest(request);
      const listUrl = openListUrl(request) ?? targetUrl(request);
      pendingNavigatorUrl = listUrl;
      return listUrl;
    }

    /**
     * Records that a guard answered the context object `url` still asks for with `id`, an object it remembered, so the page
     * counts as requested although the user was not sent to choose. Continues the stored request when it is for `url`.
     */
    function resolveRoutingRequest(url: string, id: string): void {
      const asked = canonicalUrl(url);
      const stored = store.routingRequest();
      const request = stored && !isComplete(stored) && targetUrl(stored) === pathOf(asked) ? stored : requestFor(asked);
      if (!request) return;
      const next = choose(request, id);
      patchState(store, { routingRequest: next });
      storeRoutingRequest(next);
      pendingNavigatorUrl = targetUrl(next);
    }

    /**
     * Records the object chosen for the open context object. Opens the list for the next one, or the target once every
     * object is chosen, which finishes the request but keeps it, as the source of the chosen contexts.
     */
    async function chooseRoutingContext(id: string): Promise<void> {
      const request = store.routingRequest();
      if (request) await continueRoutingRequest(choose(request, id));
    }

    /**
     * Replaces the object chosen for the context `name` with `id`, or asks for it again when `id` is left out. Resolves
     * `false`, doing nothing, when the stored request holds no choice of that context.
     */
    async function rechooseRoutingContext(name: string, id?: string): Promise<boolean> {
      const request = store.routingRequest();
      const reopened = request && reopen(request, name);
      if (!reopened) return false;
      await continueRoutingRequest(id === undefined ? reopened : choose(reopened, id));
      return true;
    }

    async function continueRoutingRequest(request: RoutingRequest): Promise<void> {
      patchState(store, { routingRequest: request });
      storeRoutingRequest(request);
      await navigate(openListUrl(request) ?? targetUrl(request));
    }

    function clearRoutingRequest(): void {
      patchState(store, { routingRequest: undefined });
      storeRoutingRequest(undefined);
    }

    /**
     * Replaces the routing request with `request` without navigating, and expects the navigation to `pendingUrl` as the store's own. Used when
     * choices were filled in from what was remembered before the guard redirects.
     */
    function adoptRoutingRequest(request: RoutingRequest, pendingUrl: string): void {
      patchState(store, { routingRequest: request });
      storeRoutingRequest(request);
      pendingNavigatorUrl = pendingUrl;
    }

    function restoreStoredRoutingRequest(): void {
      const request = readStoredRoutingRequest();
      if (request && !store.routingRequest()) patchState(store, { routingRequest: request });
    }

    /**
     * The request a page loaded by its URL starts with: a refresh loses the store, but the route still names the context
     * object its list was filtered by. Restored once, on the first navigation, from the matched route.
     */
    function restoreRoutingRequestFromRoute(): void {
      const chain: ActivatedRouteSnapshot[] = [];
      for (let current: ActivatedRouteSnapshot | null = router.routerState.snapshot.root; current; current = current.firstChild) chain.push(current);
      const contextName = chain.map((route) => route.data?.[FILTER_BY_CONTEXT_ROUTE_DATA_KEY]).find((name): name is string => typeof name === 'string' && name.length > 0);
      if (!contextName) return;
      const id = Object.assign({}, ...chain.map((route) => route.params))[contextName] as string | undefined;
      // The request is for the filtered list, also when the page is a record opened from it.
      const filtered = chain.findIndex((route) => route.routeConfig?.data?.[FILTER_BY_CONTEXT_ROUTE_DATA_KEY] === contextName);
      const mounted = segmentsOf(chain.slice(0, filtered + 1).map((route) => route.routeConfig?.path ?? '').join('/'));
      const template = mounted.at(-1) === BaseUrlSegments.ListForm ? mounted : [...mounted, BaseUrlSegments.ListForm];
      const request = id === undefined ? undefined : restoredRequest(template, contextName, id);
      if (request && !store.routingRequest()) {
        patchState(store, { routingRequest: request });
        storeRoutingRequest(request);
      }
    }

    /**
     * Ends the routing request when a navigation the store did not make leaves it: a normal route like `/race/list` is
     * not context-object aware. Navigation inside the request's chain keeps it.
     */
    function endRoutingRequestOnNormalRoute(url: string, previousUrl: string | undefined): void {
      const request = store.routingRequest();
      if (request && !staysInRequest(request, url, previousUrl)) clearRoutingRequest();
    }

    /**
     * Ends the request when a navigation the store made itself (a tab, back, save) lands on a list that is not the
     * request's own. Every other screen opened from within, such as a linked record's details, keeps it, and so does a
     * list opened only to pick a value for a form.
     */
    function endRoutingRequestOnOtherList(url: string): void {
      const request = store.routingRequest();
      if (request && !store.roundTripOpen() && isOtherList(request, url)) clearRoutingRequest();
    }

    function initializeNavigationTracking(): void {
      restoreStoredRoutingRequest();
      let restoredOnFirstNavigation = false;
      let previousUrl = readRoutingRequestUrl();
      routerEventsSubscription ??= router.events.subscribe((event) => {
        // The router reports a navigation to the URL it is already on only as skipped, so release its pending target.
        if (event instanceof NavigationSkipped) {
          pendingNavigatorUrl = undefined;
          return;
        }
        if (!(event instanceof NavigationEnd)) {
          return;
        }

        const reachedUrl = pathOf(canonicalUrl(event.urlAfterRedirects));
        const isRefresh = !restoredOnFirstNavigation && reachedUrl === previousUrl;
        if (!restoredOnFirstNavigation) {
          restoredOnFirstNavigation = true;
          restoreRoutingRequestFromRoute();
        }
        if (isPendingNavigatorUrl([event.url, event.urlAfterRedirects])) {
          pendingNavigatorUrl = undefined;
          endRoutingRequestOnOtherList(reachedUrl);
        } else {
          clearPayloadStacks();
          if (!isRefresh) endRoutingRequestOnNormalRoute(reachedUrl, previousUrl);
        }
        previousUrl = reachedUrl;
        storeRoutingRequestUrl(store.routingRequest() ? reachedUrl : undefined);

        determineActiveRouteSegment();
      });
    }

    function destroyNavigationTracking(): void {
      routerEventsSubscription?.unsubscribe();
      routerEventsSubscription = undefined;
    }

    async function navigateBack(defaultUrl?: string): Promise<void> {
      const goTo = store.returnTo() ? store.returnTo() : defaultUrl;
      const requestPayloads = clonePayloads(store.requestPayloads());
      const lastKey = lastKeyOf(requestPayloads);
      if (lastKey !== undefined && !isPickerListUrl(goTo, store.entityName())) requestPayloads.delete(lastKey);
      const returnToStack = store.returnToStack();
      const returnTo = returnToStack[returnToStack.length - 1] ?? '';
      patchState(store, { requestPayloads, returnTo, returnToStack: returnToStack.slice(0, -1) });
      if (goTo) {
        pendingNavigatorUrl = goTo;
        await router
          .navigateByUrl(goTo)
          .then()
          .catch((error) => {
            pendingNavigatorUrl = undefined;
            patchState(store, { navigationError: error.message });
          });
      } else await navigateToList(store.entityName());
    }

    /**
     * Walks the breadcrumb back up to `index`.
     *
     * Deliberately without a `returnTo`: going *up* means the form landed on should fall back to its own
     * back target — the owner's form for an embedded level, its own list for the root — rather than to the
     * level the user just left, which would make Cancel come straight back down.
     */
    async function navigateToBreadcrumbLevel(index: number): Promise<void> {
      const level = store.breadcrumb()[index];
      if (!level) return;

      patchState(store, { entityName: level.entityName, returnTo: '', returnToStack: [] });
      // A context object's own address (`race/<id>`) leads to the list of its parts; the level's own screen is its form.
      const isContextObject = level.workingContext !== undefined && !level.url.startsWith(`${level.baseUrl}/${WORKING_CONTEXT_SEGMENT}/`);
      await navigate(isContextObject ? `${level.url}/${BaseUrlSegments.DetailsForm}` : level.url);
    }

    async function navigateToDetails(entityName: string, id: string, returnTo?: string, payload?: NavigationPayload) {
      patchState(store, { entityName });
      pushPayload(payload);
      if (store.activeRouteSegment() !== RouteSegments.DETAILS_ROUTE) {
        const snakeCaseEntityName = snakeCaseName(entityName);
        const baseUrl = determineBaseUrl(entityName);
        const detailsFormPath = baseUrl + '/' + snakeCaseEntityName + '/' + id + '/details';
        await navigateToUrl(detailsFormPath, returnTo);
      }
    }

    /**
     * One of the entity's extra tabs, built on the same prefix as its details form so both tabs of one row
     * address the same record. Guarded against re-navigating to the tab already open, as
     * {@link navigateToDetails} is — clicking the active link should be inert, not a reload.
     */
    async function navigateToTab(entityName: string, id: string, segment: string, returnTo?: string, payload?: NavigationPayload) {
      patchState(store, { entityName });
      pushPayload(payload);
      if (store.activeRouteSegment() === RouteSegments.ENTITY_TAB_ROUTE && store.activeTabSegment() === segment) return;

      const baseUrl = determineBaseUrl(entityName);
      await navigateToUrl(`${baseUrl}/${snakeCaseName(entityName)}/${id}/${segment}`, returnTo);
    }

    async function navigateToList(entityName: string, returnTo?: string, payload?: NavigationPayload) {
      patchState(store, { entityName });
      pushPayload(payload);
      const snakeCaseEntityName = snakeCaseName(entityName);
      const baseUrl = determineBaseUrl(entityName);
      const goToUrl = baseUrl + '/' + snakeCaseEntityName + '/list';
      if (store.activeRouteSegment() !== RouteSegments.LIST_ROUTE) {
        await navigateToUrl(goToUrl, returnTo);
      }
    }

    async function navigateToRelated(relatedTypeName: string, id: string, returnTo?: string, payload?: NavigationPayload) {
      patchState(store, { entityName: relatedTypeName });
      pushPayload(payload);
      const registeredPath = entityRouteRegistry.detailsPath(relatedTypeName, id);
      if (registeredPath) {
        await navigateToUrl(registeredPath, returnTo);
        return;
      }
      const snakeCaseEntityName = snakeCaseName(relatedTypeName);
      const baseUrl = determineBaseUrl();
      const detailsFormPath = baseUrl + '/' + snakeCaseEntityName + '/' + id + '/details';
      await navigateToUrl(detailsFormPath, returnTo);
    }

    /**
     * Drills into an embedded child, whose screens hang below the form the user is on:
     * `.../test-entity/1/details` + `embedded-component/embedded_1_1/details`.
     *
     * Deliberately not routed through {@link EntityRouteRegistry} the way {@link navigateToRelated} is — an
     * embedded child has no absolute path, because the same child type appears under every owner that
     * carries it. Appending to the current URL is what preserves the position that identifies the row.
     */
    /**
     * The form of the entity an embedded child hangs under: its own `<entity>/<id>/details` tail removed.
     * Derived from the URL rather than remembered, so it still holds after a reload — where nothing was
     * remembered — and `navigateBack` does not fall through to the child's own list.
     */
    function determineOwnerUrl(): string {
      const currentUrl = determineCurrentUrl();
      return levelUpUrl(levelUpUrl(levelUpUrl(currentUrl)));
    }

    async function navigateToEmbedded(embeddedTypeName: string, id: string, payload?: NavigationPayload) {
      patchState(store, { entityName: embeddedTypeName });
      pushPayload(payload);
      const currentUrl = determineCurrentUrl();
      const embeddedFormPath = `${currentUrl}/${snakeCaseName(embeddedTypeName)}/${id}/${BaseUrlSegments.DetailsForm}`;
      await navigateToUrl(embeddedFormPath, currentUrl);
    }

    async function navigateToRelatedList(relatedTypeName: string, returnTo?: string, payload?: NavigationPayload) {
      patchState(store, { entityName: relatedTypeName });
      pushPayload(payload);
      const registeredPath = entityRouteRegistry.listPath(relatedTypeName);
      if (registeredPath) {
        await navigateToUrl(registeredPath, returnTo);
        return;
      }
      const snakeCaseEntityName = snakeCaseName(relatedTypeName);
      const baseUrl = determineBaseUrl();
      const listPath = baseUrl + '/' + snakeCaseEntityName + '/list';
      await navigateToUrl(listPath, returnTo);
    }

    function setEntityName(entityName: string): void {
      patchState(store, { entityName });
    }

    function pushPayload(payload?: NavigationPayload): void {
      if (!payload) return;
      const requestPayloads = clonePayloads(store.requestPayloads());
      setLast(requestPayloads, payloadKey(payload), payload);
      patchState(store, { requestPayloads });
    }

    function popRequestPayload(attrName?: string): NavigationPayload | undefined {
      const requestPayloads = clonePayloads(store.requestPayloads());
      const key = attrName ?? lastKeyOf(requestPayloads);
      if (key === undefined || !requestPayloads.has(key)) return undefined;
      const payload = requestPayloads.get(key);
      if (store.roundTripOpen() && payload?.command === NavigatorCommand.SELECT_OR_CREATE) return payload;
      requestPayloads.delete(key);
      patchState(store, { requestPayloads });
      return payload;
    }

    function popResponsePayload(attrName?: string): NavigationPayload | undefined {
      const responsePayloads = clonePayloads(store.responsePayloads());
      const key = attrName ?? lastKeyOf(responsePayloads);
      if (key === undefined || !responsePayloads.has(key)) return undefined;
      const payload = responsePayloads.get(key);
      responsePayloads.delete(key);
      patchState(store, { responsePayloads });
      return payload;
    }

    function pushResponsePayload(payload: NavigationPayload): void {
      const responsePayloads = clonePayloads(store.responsePayloads());
      setLast(responsePayloads, payloadKey(payload), payload);
      patchState(store, { responsePayloads });
    }

    async function navigateToUrl(url: string, returnTo?: string) {
      const nextReturnTo = returnTo || router.url;
      const previousReturnTo = store.returnTo();
      const returnToStack = previousReturnTo && previousReturnTo !== nextReturnTo ? [...store.returnToStack(), previousReturnTo] : store.returnToStack();
      patchState(store, { returnTo: nextReturnTo, returnToStack });
      await navigate(url);
    }

    /** The navigation itself, without the `returnTo` bookkeeping the callers differ on. */
    async function navigate(url: string): Promise<void> {
      pendingNavigatorUrl = url;
      patchState(store, { navigateTo: url });
      await router
        .navigateByUrl(url)
        .then(() => determineActiveRouteSegment())
        .catch((error) => {
          pendingNavigatorUrl = undefined;
          patchState(store, { navigationError: error.message });
        });
    }

    return {
      determineCurrentUrl,
      determineOwnerUrl,
      determineActiveRouteSegment,
      navigateBack,
      navigateToBreadcrumbLevel,
      navigateToDetails,
      navigateToEmbedded,
      navigateToList,
      navigateToRelated,
      navigateToRelatedList,
      navigateToTab,
      navigateToUrl,
      registerTabSegments,
      showsScreenOf,
      destroyNavigationTracking,
      initializeNavigationTracking,
      beginRoundTrip,
      hasRoundTrip,
      keepFormSnapshot,
      popFormSnapshot,
      popRequestPayload,
      popResponsePayload,
      pushResponsePayload,
      setEntityName,
      beginRoutingRequest,
      startRoutingRequest,
      resolveRoutingRequest,
      chooseRoutingContext,
      rechooseRoutingContext,
      clearRoutingRequest,
      adoptRoutingRequest,
    };
  }),
  withHooks((store) => ({
    onInit: () => {
      store.determineActiveRouteSegment();
      store.initializeNavigationTracking();
    },
    onDestroy: () => {
      store.destroyNavigationTracking();
    },
  })),
);

export function BaseFormNavigatorStore(entityName: string) {
  return signalStoreFeature(
    withProps((_, navigatorStore = inject(BaseFormNavigatorSingletonStore)) => {
      navigatorStore.setEntityName(entityName);
      return {
        activeRouteSegment: navigatorStore.activeRouteSegment,
        activeTabSegment: navigatorStore.activeTabSegment,
        breadcrumb: navigatorStore.breadcrumb,
        entityName: navigatorStore.entityName,
        navigationError: navigatorStore.navigationError,
        navigateTo: navigatorStore.navigateTo,
        navigatorPayloads: navigatorStore.requestPayloads,
        requestPayloads: navigatorStore.requestPayloads,
        responsePayloads: navigatorStore.responsePayloads,
        returnTo: navigatorStore.returnTo,
        determineActiveRouteSegment: navigatorStore.determineActiveRouteSegment,
        determineCurrentUrl: navigatorStore.determineCurrentUrl,
        determineOwnerUrl: navigatorStore.determineOwnerUrl,
        navigateBack: navigatorStore.navigateBack,
        navigateToBreadcrumbLevel: navigatorStore.navigateToBreadcrumbLevel,
        navigateToDetails: (id: string, returnTo?: string, payload?: NavigationPayload) => navigatorStore.navigateToDetails(entityName, id, returnTo, payload),
        navigateToEmbedded: navigatorStore.navigateToEmbedded,
        navigateToList: (returnTo?: string, payload?: NavigationPayload) => navigatorStore.navigateToList(entityName, returnTo, payload),
        navigateToRelated: navigatorStore.navigateToRelated,
        navigateToRelatedList: navigatorStore.navigateToRelatedList,
        navigateToTab: (id: string, segment: string, returnTo?: string, payload?: NavigationPayload) => navigatorStore.navigateToTab(entityName, id, segment, returnTo, payload),
        navigateToUrl: navigatorStore.navigateToUrl,
        registerTabSegments: navigatorStore.registerTabSegments,
        popRequestPayload: navigatorStore.popRequestPayload,
        popResponsePayload: navigatorStore.popResponsePayload,
        pushResponsePayload: navigatorStore.pushResponsePayload,
        routingRequest: navigatorStore.routingRequest,
        startRoutingRequest: navigatorStore.startRoutingRequest,
        beginRoutingRequest: navigatorStore.beginRoutingRequest,
        chooseRoutingContext: navigatorStore.chooseRoutingContext,
        clearRoutingRequest: navigatorStore.clearRoutingRequest,
        adoptRoutingRequest: navigatorStore.adoptRoutingRequest,
      };
    }),
  );
}
