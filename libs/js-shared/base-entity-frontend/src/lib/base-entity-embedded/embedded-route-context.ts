import { ActivatedRouteSnapshot } from '@angular/router';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import type { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { BaseUrlSegments } from '../base-form-navigator/base-url-segments';
import { ENTITY_NAME_ROUTE_DATA_KEY } from '../base-form-navigator/entity-route.registry';
import { WORKING_CONTEXT_ID_PARAM, WORKING_CONTEXT_ROUTE_DATA_KEY, workingContextOfRoute } from '../working-context/working-context.url';
import { EmbeddedPath, EmbeddedPathStep, indexOfRow, readRows } from './embedded-aggregate';

/** One `<entity>/<id>/details` step of the URL: which entity, and which instance of it. */
export interface EmbeddedRouteLevel {
  entityName: string;
  /** `undefined` on a list route, {@link BaseUrlSegments.NewEntity} for a row being created. */
  entityId: string | undefined;
  /**
   * Set when this level is a **working context's** entity — `ctx/<name>/<id>` — rather than an entity's own route. It is
   * the root of the aggregate all the same: the rows below it are addressed through the URL exactly as below an entity's
   * details form, but saved through the item endpoints, as no form of the whole entity is open to save them.
   */
  workingContext?: string;
}

/** A {@link EmbeddedRouteLevel} with the two URLs the level can be navigated by. */
export interface EmbeddedBreadcrumbLevel extends EmbeddedRouteLevel {
  /** This level's own screen — its details form, or its list while no row is named. */
  url: string;
  /** The prefix the level's own `<entity>/...` segments hang off, which a sibling URL is built on. */
  baseUrl: string;
}

/** Everything the store's service needs to read and write one embedded level's rows. */
export interface EmbeddedRouteContext {
  rootEntityName: string;
  rootId: string;
  /** The working context the aggregate's root is the entity of, when it is one. See {@link EmbeddedRouteLevel.workingContext}. */
  viaWorkingContext?: string;
  /** Hops from the root down to the **owner** of these rows; `[]` when the owner is the root itself. */
  path: EmbeddedPath;
  /** The owner's attribute carrying these rows. */
  attrName: string;
  entityName: string;
  referenceIdField?: string;
  referenceIdFieldFallback?: string;
}

/**
 * The chain of entities the URL walks through, outermost first — `Test Entity/1`, then
 * `Embedded Component/embedded_1_1`, and so on. It reads the URL only, which is what makes a deep link and a
 * page refresh resolve to the same row as a drill-down.
 *
 * The entity name sits on the container route and the id on its `:entityId/details` child, and the router
 * hands both **down** to the routes nested below them. Three rules undo that inheritance:
 *
 * - a name counts only from the route that *declares* it in its config, not from every descendant that
 *   inherited it — see {@link declaredEntityName};
 * - a name repeated while the level below it still has no id is that level's own details route echoing its
 *   container, not a new level — whereas a repeat *after* an id is a genuinely self-nesting child
 *   (`app-nav-item/a/details/app-nav-item/b/details`), which `App Nav Item` needs;
 * - an id counts only from the route that actually declares `:entityId`, so a nested branch does not adopt
 *   the id of the entity it hangs under.
 */
export function readEmbeddedRouteChain(snapshot: ActivatedRouteSnapshot | null): EmbeddedRouteLevel[] {
  return readEmbeddedBreadcrumb(snapshot).map(({ entityName, entityId, workingContext }) => ({ entityName, entityId, ...(workingContext === undefined ? {} : { workingContext }) }));
}

/**
 * The same chain, each level carrying the URL of its own screen — which is what turns it into a
 * breadcrumb the user can walk back up.
 *
 * The URL is accumulated from the segments of the routes the walk passes, so a level's `url` ends at the
 * last route that belongs to *it*: `<owner>/<id>/details` for a level a row is named on. `baseUrl` stops
 * one step earlier, before the level's own entity segment, and is what a sibling list or details URL is
 * built on.
 */
export function readEmbeddedBreadcrumb(snapshot: ActivatedRouteSnapshot | null): EmbeddedBreadcrumbLevel[] {
  const snapshots: ActivatedRouteSnapshot[] = [];
  for (let current = snapshot; current; current = current.parent) snapshots.unshift(current);

  const levels: EmbeddedBreadcrumbLevel[] = [];
  let url = '';
  for (const current of snapshots) {
    const entityName = declaredEntityName(current);
    const deepestLevel = levels[levels.length - 1];
    if (typeof entityName === 'string' && entityName.length > 0 && (deepestLevel?.entityName !== entityName || deepestLevel.entityId !== undefined)) {
      const workingContext = contextOf(current);
      levels.push({ entityName, entityId: undefined, url, baseUrl: url + prefixOf(current), ...(workingContext === undefined ? {} : { workingContext }) });
    }

    url += segmentsOf(current);

    if (levels.length > 0) readEntityIdOf(current, levels[levels.length - 1]);
    if (levels.length > 0) levels[levels.length - 1].url = url;
  }

  return levels;
}

/**
 * Reads the level's id from the route that declares it. A context object's id sits on the aggregate's own route, below the route
 * that declared the entity, and that is where the level learns that it is also a working context.
 */
function readEntityIdOf(snapshot: ActivatedRouteSnapshot, level: EmbeddedBreadcrumbLevel): void {
  const contextRoute = workingContextOfRoute(snapshot);
  const entityId = snapshot.params[contextRoute?.idParam ?? BaseUrlSegments.EntityID];
  if (typeof entityId !== 'string' || !declaresEntityId(snapshot)) return;
  level.entityId = entityId;
  if (contextRoute?.aggregate) level.workingContext = contextRoute.name;
}

/**
 * The entity name this route **declares**, as opposed to one it inherited.
 *
 * `snapshot.data` is the merge of the route's own data with its ancestors', so every route below an
 * entity's container reports that entity's name — including routes that have nothing to do with it. In the
 * designer's Preview tab that produced a second, spurious level: `app-definition` declares the name,
 * `:entityId/preview` supplies the id, and the previewed application's own `home` route then reported the
 * same name *after* an id had been seen, which the repeat rule below reads as a genuinely new level. The
 * status bar showed `Demo › Demo`.
 *
 * Reading the *config* is the same distinction {@link declaresEntityId} already makes for the id, and for the
 * same reason: a level exists because some route owns an entity's URL segment, and that route is the one that
 * declares the name.
 */
function declaredEntityName(snapshot: ActivatedRouteSnapshot): unknown {
  return snapshot.routeConfig?.data?.[ENTITY_NAME_ROUTE_DATA_KEY];
}

/** True when `:entityId` — or, on a working context's route, `:contextId` — is this route's own segment rather than an inherited one. */
function declaresEntityId(snapshot: ActivatedRouteSnapshot): boolean {
  const path = snapshot.routeConfig?.path;
  return path?.includes(':' + BaseUrlSegments.EntityID) === true || (contextOf(snapshot) !== undefined && path?.includes(':' + WORKING_CONTEXT_ID_PARAM) === true);
}

/** The working context a route declares itself as the entity route of (`ctx/<name>/:contextId`), from its own config. */
function contextOf(snapshot: ActivatedRouteSnapshot): string | undefined {
  const name = snapshot.routeConfig?.data?.[WORKING_CONTEXT_ROUTE_DATA_KEY];
  return typeof name === 'string' && snapshot.routeConfig?.path?.includes(':' + WORKING_CONTEXT_ID_PARAM) ? name : undefined;
}

/**
 * What a route that declares an entity puts in front of the entity's own segment. An application may mount an entity's
 * screens on one route of several segments (`race/:race/registration`): the race belongs to the address the entity's list
 * and forms are built on, so leaving it out would lead from the registrations of one race to those of all. A route ending
 * in a parameter (`ctx/<name>/:contextId`) has no segment of the entity's own, and contributes nothing.
 */
function prefixOf(snapshot: ActivatedRouteSnapshot): string {
  const ownSegment = snapshot.routeConfig?.path?.split('/').at(-1);
  if (!ownSegment || ownSegment.startsWith(':')) return '';
  return (snapshot.url ?? []).slice(0, -1).map((segment) => '/' + segment.path).join('');
}

/** This route's own contribution to the URL — empty for a componentless or path-less route. */
function segmentsOf(snapshot: ActivatedRouteSnapshot): string {
  const segments = snapshot.url ?? [];
  return segments.map((segment) => '/' + segment.path).join('');
}

/**
 * The part of a URL chain that is **one aggregate**: the longest tail in which every level is an embedded
 * component of the level above it.
 *
 * A URL may walk through entities that have nothing to do with each other. The designer's Preview tab is the
 * case that forced this: a previewed application's screens are mounted *below* `app-definition/<id>`, so an
 * order line's chain reads `App Definition` -> `Order` -> `Order Line`. Taking the outermost level as the
 * aggregate root then asks `App Definition` for an embedded `Order` it has never heard of, and nothing
 * resolves — which showed up as every embedded list in a previewed application coming up empty, and every
 * link into an embedded row bouncing back to the form it was clicked on.
 *
 * Walking back from the deepest level and stopping at the first pair that is not a containment expresses
 * "one aggregate" without needing to know *why* the outer levels are there. For an ordinary authoring URL,
 * where the whole chain is one aggregate, it stops at the root and changes nothing.
 */
export function aggregateChainOf<Level extends EmbeddedRouteLevel>(levels: readonly Level[], descriptorOf: (entityName: string) => BaseEntityDescriptor | undefined): Level[] {
  let start = levels.length - 1;
  while (start > 0 && !!descriptorOf(levels[start - 1].entityName)?.embeddedAttrFor(levels[start].entityName)) start--;
  return levels.slice(start);
}

/**
 * Turns the URL chain into a path into the root's payload. Resolving the hops needs the payload itself,
 * because a row's position is what addresses it — the URL carries the row's *key*, and only the aggregate
 * knows where that key currently sits.
 *
 * Returns `undefined` when the chain names no embedded level, when a descriptor is missing, or when an
 * intermediate row cannot be found — a stale deep link, which the caller turns into a redirect rather than
 * into a form bound to the wrong row.
 */
export function resolveEmbeddedRouteContext(levels: readonly EmbeddedRouteLevel[], rootPayload: unknown, descriptorOf: (entityName: string) => BaseEntityDescriptor | undefined): EmbeddedRouteContext | undefined {
  if (levels.length < 2) return undefined;

  const [root, ...embeddedLevels] = levels;
  const rootId = root.entityId;
  if (!rootId) return undefined;

  return resolveEmbeddedLevels(root, rootId, embeddedLevels, rootPayload, descriptorOf);
}

function resolveEmbeddedLevels(
  root: EmbeddedRouteLevel,
  rootId: string,
  embeddedLevels: readonly EmbeddedRouteLevel[],
  rootPayload: unknown,
  descriptorOf: (entityName: string) => BaseEntityDescriptor | undefined,
): EmbeddedRouteContext | undefined {
  const path: EmbeddedPathStep[] = [];
  let ownerEntityName = root.entityName;

  for (const [levelIndex, level] of embeddedLevels.entries()) {
    const ownerDescriptor = descriptorOf(ownerEntityName);
    const attrDescriptor = ownerDescriptor?.embeddedAttrFor(level.entityName);
    if (!attrDescriptor) return undefined;

    const isDeepestLevel = levelIndex === embeddedLevels.length - 1;
    if (isDeepestLevel) {
      return contextForLevel(root, rootId, level, path, attrDescriptor);
    }

    // An intermediate level is an owner, so its own row has to be located before the walk can go deeper.
    const index = intermediateLevelIndex(rootPayload, path, level, attrDescriptor);
    if (index < 0) return undefined;

    path.push({ attrName: attrDescriptor.attrName, index });
    ownerEntityName = level.entityName;
  }

  return undefined;
}

function intermediateLevelIndex(
  rootPayload: unknown,
  path: EmbeddedPath,
  level: EmbeddedRouteLevel,
  attrDescriptor: BaseEntityAttrDescriptor,
): number {
  if (level.entityId === undefined) return -1;
  const rows = readRows(rootPayload, path, attrDescriptor.attrName);
  return indexOfRow(rows, level.entityId, attrDescriptor.referenceIdField, attrDescriptor.referenceIdFieldFallback);
}

function contextForLevel(
  root: EmbeddedRouteLevel,
  rootId: string,
  level: EmbeddedRouteLevel,
  path: EmbeddedPath,
  attrDescriptor: BaseEntityAttrDescriptor,
): EmbeddedRouteContext {
  const context: EmbeddedRouteContext = {
    rootEntityName: root.entityName,
    rootId,
    path,
    attrName: attrDescriptor.attrName,
    entityName: level.entityName,
    referenceIdField: attrDescriptor.referenceIdField,
  };
  if (root.workingContext !== undefined) context.viaWorkingContext = root.workingContext;
  if (attrDescriptor.referenceIdFieldFallback !== undefined) context.referenceIdFieldFallback = attrDescriptor.referenceIdFieldFallback;
  return context;
}
