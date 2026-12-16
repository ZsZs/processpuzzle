import { inject } from '@angular/core';
import { CanActivateFn, CanMatchFn, Route, Router, Routes, UrlSegment } from '@angular/router';
import { embeddedChildRoute, EmbeddedChildRoute } from '../base-entity.routes';
import { EntityRouteRegistry } from '../base-form-navigator/entity-route.registry';
import { ENTITY_NAME_ROUTE_DATA_KEY } from '../base-form-navigator/entity-route.registry';
import { WorkingContextEmptyStateComponent } from './working-context-empty-state.component';
import { WorkingContextService } from './working-context.service';
import { WORKING_CONTEXT_ID_PARAM, WORKING_CONTEXT_ROUTE_DATA_KEY, WORKING_CONTEXT_SEGMENT } from './working-context.url';

/** What a working context's entity is made of, for the routes that open its embedded rows. */
export interface WorkingContextAggregate {
  /** The context's entity type. With it, the context's route is the root of the URL chain its embedded screens read. */
  entityName?: string;
  /** The embedded children of that entity, as the entity's own details route mounts them; derived from its descriptor. */
  embeddedChildren?: EmbeddedChildRoute[];
}

/**
 * The routes of `routes` bound to the context `contextName`, mounted twice:
 *
 * - `ctx/<name>/:contextId/<route>` resolves the active entity, through {@link workingContextGuard}. A bare
 *   `ctx/<name>/<id>` lands on the first route.
 * - `ctx/<name>/<route>` is the same view **without** a context. It goes to the context entity's list to choose one,
 *   remembering the view asked for so that choosing continues there; with no list to go to it renders the
 *   "Select a …" empty state instead. It restores the last active entity first when the context persists to localStorage.
 *
 * The id branch refuses an id that equals the first segment of one of the views, which is what keeps
 * `ctx/warehouse/zones` the empty state rather than a warehouse called `zones`.
 *
 * Nest a child context by calling this again inside `routes`; its URL then reads
 * `ctx/site/<id>/ctx/warehouse/<id>/...`.
 */
export function workingContextRoutes(contextName: string, routes: Routes, aggregate: WorkingContextAggregate = {}): Routes {
  const embeddedBranches = (aggregate.embeddedChildren ?? []).map((child) => embeddedChildRoute(child));
  const viewSegments = routes.map((route) => firstSegment(route.path)).filter((segment): segment is string => !!segment);
  // The branches are routes of the context as well: an id named like one would swallow its URL.
  const reservedSegments = [...viewSegments, ...embeddedBranches.map((branch) => firstSegment(branch.path)).filter((segment): segment is string => !!segment)];
  // A nested context's own `ctx` branch is not a view the user lands on.
  const landing = viewSegments.find((segment) => segment !== WORKING_CONTEXT_SEGMENT);
  const data = { [WORKING_CONTEXT_ROUTE_DATA_KEY]: contextName };
  return [
    {
      path: `${WORKING_CONTEXT_SEGMENT}/${contextName}/:${WORKING_CONTEXT_ID_PARAM}`,
      // The entity name makes the route a level of the URL chain the embedded screens read their aggregate from.
      data: aggregate.entityName ? { ...data, [ENTITY_NAME_ROUTE_DATA_KEY]: aggregate.entityName } : data,
      canMatch: [idIsNotAView(reservedSegments)],
      canActivate: [workingContextGuard],
      children: [...(landing ? [{ path: '', redirectTo: landing, pathMatch: 'full' as const }] : []), ...routes, ...embeddedBranches],
    },
    {
      path: `${WORKING_CONTEXT_SEGMENT}/${contextName}`,
      data,
      canActivate: [restoreWorkingContextGuard],
      children: [{ path: '**', component: WorkingContextEmptyStateComponent, canActivate: [chooseFromListGuard] }],
    },
  ];
}

/**
 * Makes the entity named in the URL the active one. An id the entity's store cannot load is not an error page:
 * the same view is shown without a context, so the user can pick another.
 */
export const workingContextGuard: CanActivateFn = async (route, state) => {
  const service = inject(WorkingContextService);
  const router = inject(Router);
  const name = route.routeConfig?.data?.[WORKING_CONTEXT_ROUTE_DATA_KEY] as string;
  const id = route.params[WORKING_CONTEXT_ID_PARAM] as string;

  if (await service.load(name, id)) {
    service.remember(name, id);
    return true;
  }
  service.forget(name, id);
  return router.parseUrl(state.url.replace(`/${WORKING_CONTEXT_SEGMENT}/${name}/${id}`, `/${WORKING_CONTEXT_SEGMENT}/${name}`));
};

/**
 * A context view opened without a context goes to the list of the context's entity, which offers "Set as context object";
 * the view asked for is remembered, and choosing an object continues there. Without a list the empty state stays.
 */
export const chooseFromListGuard: CanActivateFn = (route, state) => {
  const service = inject(WorkingContextService);
  const router = inject(Router);
  const entityRoutes = inject(EntityRouteRegistry);
  const name = route.routeConfig?.data?.[WORKING_CONTEXT_ROUTE_DATA_KEY] as string;
  const entityName = service.definitionOf(name)?.entityName;
  const list = entityName ? entityRoutes.listPath(entityName) : undefined;
  if (!list) return true;

  service.rememberTarget(name, state.url.split(/[?#]/)[0]);
  return router.parseUrl(list);
};

/** A context view opened without a context continues with the last active entity, when the context persists it. */
export const restoreWorkingContextGuard: CanActivateFn = (route, state) => {
  const service = inject(WorkingContextService);
  const router = inject(Router);
  const name = route.routeConfig?.data?.[WORKING_CONTEXT_ROUTE_DATA_KEY] as string;
  const lastId = service.lastId(name);
  if (!lastId) return true;

  const prefix = `/${WORKING_CONTEXT_SEGMENT}/${name}`;
  const at = state.url.split(/[?#]/)[0].lastIndexOf(prefix);
  if (at < 0) return true;
  return router.parseUrl(state.url.slice(0, at + prefix.length) + '/' + encodeURIComponent(lastId) + state.url.slice(at + prefix.length));
};

// region private helper functions
function firstSegment(path: string | undefined): string | undefined {
  const segment = path?.split('/')[0];
  return segment && !segment.startsWith(':') && segment !== '**' ? segment : undefined;
}

function idIsNotAView(viewSegments: string[]): CanMatchFn {
  return (_route: Route, segments: UrlSegment[]) => !viewSegments.includes(segments[2]?.path ?? '');
}
// endregion
