import { inject } from '@angular/core';
import { ActivatedRouteSnapshot, CanActivateFn, Router } from '@angular/router';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseEntityDescriptorRegistry } from '../base-entity-facade/base-entity-descriptor.registry';
import { findRow, readRows } from '../base-entity-embedded/embedded-aggregate';
import { loadRootEntity } from '../base-entity-embedded/embedded-aggregate.guard';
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
  const name = route.routeConfig?.data?.[WORKING_CONTEXT_ROUTE_DATA_KEY] as string;
  const entityName = route.routeConfig?.data?.[CONTEXT_OBJECT_ENTITY_ROUTE_DATA_KEY] as string;
  const key = route.params[AGGREGATE_ID_PARAM] as string;
  const owner = readEmbeddedRouteChain(route).at(-2);
  if (owner) service.ensureContextRow(entityName, owner.entityName);

  if (key !== UNKNOWN_CONTEXT_OBJECT_ID) {
    if (await rowExists(route, key)) service.remember(name, key, owner?.entityId);
    else service.forget(name, key, owner?.entityId);
    return true;
  }

  const prefix = urlBefore(route);
  const remembered = service.lastId(name, owner?.entityId);
  if (remembered && (await rowExists(route, remembered))) return router.parseUrl(withKey(state.url, prefix, key, remembered));

  service.rememberTarget(name, withKey(state.url, prefix, key, UNKNOWN_CONTEXT_OBJECT_ID));
  return router.parseUrl(`${prefix}/list`);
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
  return !!context && !!findRow(readRows(payload, context.path, context.attrName), key, context.referenceIdField);
}

/** The URL up to — not including — the row's key: every segment the routes down to this one matched, but the last. */
function urlBefore(route: ActivatedRouteSnapshot): string {
  const segments = route.pathFromRoot.flatMap((snapshot) => snapshot.url.map((segment) => segment.path));
  return '/' + segments.slice(0, -1).map(encodeURIComponent).join('/');
}

/** The same URL with the row's key replaced. */
function withKey(url: string, prefix: string, key: string, replacement: string): string {
  const path = url.split(/[?#]/)[0];
  const keyed = `${prefix}/${encodeURIComponent(key)}`;
  return path.startsWith(keyed) ? `${prefix}/${encodeURIComponent(replacement)}${path.slice(keyed.length)}` : path;
}
// endregion
