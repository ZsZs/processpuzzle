import { inject } from '@angular/core';
import { ActivatedRouteSnapshot, CanActivateFn, PRIMARY_OUTLET, Router, UrlSegment, UrlTree } from '@angular/router';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseEntityDescriptorRegistry } from '../base-entity-facade/base-entity-descriptor.registry';
import { findRow, readRows } from '../base-entity-embedded/embedded-aggregate';
import { loadRootEntity } from '../base-entity-embedded/embedded-aggregate.guard';
import { BaseFormNavigatorSingletonStore } from '../base-form-navigator/base-form-navigator.store';
import { aggregateChainOf, readEmbeddedRouteChain, resolveEmbeddedRouteContext } from '../base-entity-embedded/embedded-route-context';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { CONTEXT_OBJECT_ENTITY_ROUTE_DATA_KEY } from './context-object.guard';
import { WorkingContextService } from './working-context.service';
import { AGGREGATE_ID_PARAM, UNKNOWN_CONTEXT_OBJECT_ID, WORKING_CONTEXT_ROUTE_DATA_KEY } from './working-context.url';

/**
 * Guards `<aggregate>/<id>/<part>/<row key>/<its part>/list` of a part whose rows can be picked as a **context row**.
 *
 * - A real key that names a row of the owner makes it the owner's last row, remembered per owner. One that names no row is forgotten, and
 *   the route activates — `embeddedAggregateGuard`, which runs beside this guard, sends the user back to the owner.
 * - The key `unknown` stands for "whichever row I was working with in this owner". The remembered row replaces it; with none, the user is
 *   sent to the part's list to choose, and the URL asked for is kept so choosing continues there.
 *
 * It remembers here, not in a guard of its own after `embeddedAggregateGuard`: a route's guards all run at once, not in turn.
 */
export const contextRowGuard: CanActivateFn = async (route, state) => {
  const service = inject(WorkingContextService);
  const router = inject(Router);
  const navigator = inject(BaseFormNavigatorSingletonStore);
  const name = route.routeConfig?.data?.[WORKING_CONTEXT_ROUTE_DATA_KEY] as string;
  const entityName = route.routeConfig?.data?.[CONTEXT_OBJECT_ENTITY_ROUTE_DATA_KEY] as string;
  const key = route.params[AGGREGATE_ID_PARAM] as string;
  const owner = readEmbeddedRouteChain(route).at(-2);
  if (owner) service.ensureContextRow(entityName, owner.entityName);

  const location = locateRowKey(router, route, state.url);
  if (!location) return true;

  if (key !== UNKNOWN_CONTEXT_OBJECT_ID) {
    if (await rowExists(route, key)) service.remember(name, key, owner?.entityId);
    else service.forget(name, key, owner?.entityId);
    return true;
  }

  const remembered = service.lastId(name, owner?.entityId);
  if (remembered && (await rowExists(route, remembered))) {
    navigator.resolveRoutingRequest(state.url, remembered);
    return withRowKey(location, remembered);
  }

  service.rememberTarget(name, state.url);
  return partListOf(location);
};

// region private helper functions
/** True when the aggregate's payload holds a row of this part under `key`. */
async function rowExists(route: ActivatedRouteSnapshot, key: string): Promise<boolean> {
  const registry = inject(BaseEntityDescriptorRegistry);
  const descriptorOf = (entityName: string) => registry.getDescriptor(entityName);
  const chain = aggregateChainOf(readEmbeddedRouteChain(route), descriptorOf);
  const root = chain[0];
  const rootStore = root?.entityId ? registry.getStore<BaseEntityStoreApi<BaseEntity>>(root.entityName) : undefined;
  const payload = rootStore && root?.entityId ? await loadRootEntity(rootStore, root.entityId) : undefined;
  if (!payload) return false;

  // The chain ends in the row itself; the context of its collection is that of the chain without the row's key.
  const context = resolveEmbeddedRouteContext([...chain.slice(0, -1), { ...chain[chain.length - 1], entityId: undefined }], payload, descriptorOf);
  return !!context && !!findRow(readRows(payload, context.path, context.attrName), key, context.referenceIdField, context.referenceIdFieldFallback);
}

/**
 * Where the row's key sits in the URL the user asked for, found in the parsed segments. A string prefix of the URL cannot be used: the
 * serialized URL carries the locale (`/en/…`) that the route segments do not, so the two never match. The segments below the row are the
 * ones its child routes matched, so the key is counted from the end. Undefined when the segment there is not the row's own key.
 */
function locateRowKey(router: Router, route: ActivatedRouteSnapshot, url: string): RowKeyLocation | undefined {
  const tree = router.parseUrl(url);
  const primary = tree.root.children[PRIMARY_OUTLET];
  const key = route.url.at(-1)?.path;
  let below = 0;
  for (let child = route.firstChild; child; child = child.firstChild) below += child.url.length;
  const index = (primary?.segments.length ?? 0) - 1 - below;
  if (!primary || key === undefined || primary.segments[index]?.path !== key) return undefined;
  return { tree, segments: primary.segments, index };
}

/** The URL asked for, with the row's key replaced. */
function withRowKey(location: RowKeyLocation, replacement: string): UrlTree {
  location.segments[location.index] = new UrlSegment(replacement, {});
  return location.tree;
}

/** The part's own list: everything up to the row's key, then `list`. */
function partListOf(location: RowKeyLocation): UrlTree {
  location.segments.splice(location.index, location.segments.length - location.index, new UrlSegment('list', {}));
  return location.tree;
}

interface RowKeyLocation {
  tree: UrlTree;
  segments: UrlSegment[];
  index: number;
}
// endregion
