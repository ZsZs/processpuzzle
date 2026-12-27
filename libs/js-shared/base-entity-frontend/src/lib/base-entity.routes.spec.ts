import { InjectionToken } from '@angular/core';
import { Route, Routes } from '@angular/router';
import { describe, expect, it } from 'vitest';
import type { EntityTabDescriptor } from './base-entity/base-entity.descriptor';
import { EmbeddedEntityHostComponent } from './base-entity-embedded/embedded-entity-host.component';
import { baseEntityRoutes, BASE_ENTITY_ROUTES, EmbeddedChildRoute } from './base-entity.routes';
import { BaseEntityFormComponent } from './base-form/base-entity-form.component';
import { EMBEDDED_ENTITY_ROUTE_DATA_KEY, ENTITY_NAME_ROUTE_DATA_KEY, TAB_ENTITY_ROUTE_DATA_KEY } from './base-form-navigator/entity-route.registry';
import { BaseEntityListComponent } from './base-list/base-entity-list.component';

const embeddedComponentFacade = new InjectionToken<never>('EMBEDDED_COMPONENT_FACADE');
const embeddedDetailFacade = new InjectionToken<never>('EMBEDDED_DETAIL_FACADE');

function detailsRouteOf(routes: Routes): Route {
  const route = routes.find((candidate) => candidate.component === BaseEntityFormComponent);
  if (!route) throw new Error('no details route');
  return route;
}

/** `loadChildren` may return `Routes` synchronously, which is what lets a branch expand one level at a time. */
function expand(route: Route): Routes {
  return route.loadChildren?.() as Routes;
}

describe('baseEntityRoutes', () => {
  it('produces the list and details routes of a stand-alone entity', () => {
    const routes = baseEntityRoutes();

    expect(routes.map((route) => route.path)).toEqual(['', ':entityId/details', 'list']);
    expect(detailsRouteOf(routes).component).toBe(BaseEntityFormComponent);
    expect(routes.find((route) => route.path === 'list')?.component).toBe(BaseEntityListComponent);
  });

  it('leaves the details route childless when there is nothing embedded to mount', () => {
    expect(detailsRouteOf(baseEntityRoutes()).loadChildren).toBeUndefined();
    expect(detailsRouteOf(BASE_ENTITY_ROUTES).loadChildren).toBeUndefined();
  });

  /**
   * An extra tab is a screen *of the entity*, so its route is a sibling of the details form sharing the same
   * `<entity>/<id>` prefix — not a child of it. The prefix is what
   * BaseFormNavigatorSingletonStore.determineBaseUrl counts back over, so the shape has to match exactly.
   */
  it('mounts a sibling route per extra tab, on the details route prefix', () => {
    const routes = baseEntityRoutes([], [{ segment: 'content', i18nKey: 'x.tabs.content', component: BaseEntityListComponent }]);

    expect(routes.map((route) => route.path)).toEqual(['', ':entityId/details', ':entityId/content', 'list']);
    expect(routes.find((route) => route.path === ':entityId/content')?.component).toBe(BaseEntityListComponent);
  });

  it('adds nothing for a caller that declares no extra tab', () => {
    expect(baseEntityRoutes().map((route) => route.path)).toEqual(['', ':entityId/details', 'list']);
  });

  it('leaves a leaf tab exactly as it was, with no children and no guard', () => {
    const routes = baseEntityRoutes([], [{ segment: 'content', i18nKey: 'x.tabs.content', component: BaseEntityListComponent }]);
    const tab = routes.find((route) => route.path === ':entityId/content');

    expect(tab).toEqual({ path: ':entityId/content', component: BaseEntityListComponent });
  });

  it('passes a lazy tab component through to the router', () => {
    const loadComponent = () => Promise.resolve(BaseEntityListComponent);
    const routes = baseEntityRoutes([], [{ segment: 'content', i18nKey: 'x.tabs.content', loadComponent }]);
    const tab = routes.find((route) => route.path === ':entityId/content');

    expect(tab).toEqual({ path: ':entityId/content', loadComponent });
  });

  it('carries a container tab’s children and guard onto its route', () => {
    const guard = () => true;
    const routes = baseEntityRoutes([], [{ segment: 'preview', i18nKey: 'x.tabs.preview', component: BaseEntityListComponent, children: [], canMatch: [guard] }]);
    const tab = routes.find((route) => route.path === ':entityId/preview');

    expect(tab?.canMatch).toEqual([guard]);
    // An empty array, not undefined: the router reads `children` fresh on every recognition, so a guard can
    // fill it in — which is the whole point of a tab opting in.
    expect(tab?.children).toEqual([]);
  });

  /**
   * The same `Routes` array is spread into more than one place in a real config — `BASE_APP_ROUTES` is
   * mounted under the designer and standalone — so a guard assigning `route.children` must not be writing
   * through an array shared with the other mount.
   */
  it('gives each call its own children array rather than aliasing the descriptor’s', () => {
    const tab = { segment: 'preview', i18nKey: 'x.tabs.preview', component: BaseEntityListComponent, children: [] as Routes };

    const first = baseEntityRoutes([], [tab]).find((route) => route.path === ':entityId/preview');
    const second = baseEntityRoutes([], [tab]).find((route) => route.path === ':entityId/preview');

    expect(first?.children).not.toBe(second?.children);
    expect(first?.children).not.toBe(tab.children);
  });

  it('hangs an embedded child below the details route, under its snake-cased entity name', () => {
    const routes = baseEntityRoutes([{ entityName: 'Embedded Component', facade: embeddedComponentFacade }]);

    const [child] = expand(detailsRouteOf(routes));

    expect(child.path).toBe('embedded-component');
    expect(child.component).toBe(EmbeddedEntityHostComponent);
    expect(child.data).toMatchObject({ [ENTITY_NAME_ROUTE_DATA_KEY]: 'Embedded Component', [EMBEDDED_ENTITY_ROUTE_DATA_KEY]: true });
    expect(child.canActivate).toHaveLength(1);
  });

  /**
   * `.../test-entity/1/details/embedded-component/embedded_1_1/details` — the nesting carries the position.
   * Only the details form: the rows are listed on the owner's form, which is also the only way here, so a
   * list of its own would be a second door to the same room.
   */
  it('gives the embedded child a details route one level down, and no list', () => {
    const routes = baseEntityRoutes([{ entityName: 'Embedded Component', facade: embeddedComponentFacade }]);

    const [child] = expand(detailsRouteOf(routes));

    expect(expand(child).map((route) => route.path)).toEqual([':entityId/details']);
  });

  it("mounts an embedded child's own tabs beside its details route, and names the child in their data", async () => {
    const stateTab = { segment: 'state-machine', i18nKey: 'state', component: class {} } as unknown as EntityTabDescriptor;
    const routes = baseEntityRoutes([{ entityName: 'Embedded Component', facade: embeddedComponentFacade, extraTabs: async () => [stateTab] }]);

    const [child] = expand(detailsRouteOf(routes));
    const branch = (await child.loadChildren?.()) as Routes;

    const tab = branch.find((route) => route.path === ':entityId/state-machine');
    expect(tab?.component).toBe(stateTab.component);
    expect(tab?.data).toEqual({ [TAB_ENTITY_ROUTE_DATA_KEY]: 'Embedded Component' });
  });

  /**
   * The branch route names the entity, the details route below it names the row — so only the latter can tell
   * a link to a row that has since been deleted from a valid one.
   */
  it('guards the embedded details route as well as the branch above it, and neither of a stand-alone entity', () => {
    const routes = baseEntityRoutes([{ entityName: 'Embedded Component', facade: embeddedComponentFacade }]);

    const [child] = expand(detailsRouteOf(routes));

    expect(detailsRouteOf(expand(child)).canActivate).toEqual(child.canActivate);
    expect(detailsRouteOf(routes).canActivate).toBeUndefined();
  });

  it('carries the caller’s extra providers alongside the active facade', () => {
    const scope = { provide: new InjectionToken('SCOPE'), useValue: 'embedded_component' };
    const routes = baseEntityRoutes([{ entityName: 'Embedded Component', facade: embeddedComponentFacade, providers: [scope] }]);

    const [child] = expand(detailsRouteOf(routes));

    expect(child.providers).toHaveLength(2);
    expect(child.providers?.[1]).toBe(scope);
  });

  it('mounts several embedded children side by side', () => {
    const routes = baseEntityRoutes([
      { entityName: 'Embedded Component', facade: embeddedComponentFacade },
      { entityName: 'Embedded Detail', facade: embeddedDetailFacade },
    ]);

    expect(expand(detailsRouteOf(routes)).map((route) => route.path)).toEqual(['embedded-component', 'embedded-detail']);
  });

  it('nests a child of a child', () => {
    const routes = baseEntityRoutes([
      {
        entityName: 'Embedded Component',
        facade: embeddedComponentFacade,
        children: () => [{ entityName: 'Embedded Detail', facade: embeddedDetailFacade }],
      },
    ]);

    const [component] = expand(detailsRouteOf(routes));
    const [detail] = expand(detailsRouteOf(expand(component)));

    expect(detail.path).toBe('embedded-detail');
    expect(detail.data).toMatchObject({ [ENTITY_NAME_ROUTE_DATA_KEY]: 'Embedded Detail' });
  });

  /**
   * `App Nav Item` nests inside `App Nav Item`, so the branch is an infinite structure. Expanding it lazily —
   * one level per navigation — is what keeps it finite at any moment.
   */
  it('expands a self-referential child one level at a time instead of recursing forever', () => {
    const navItem: EmbeddedChildRoute = { entityName: 'App Nav Item', facade: embeddedComponentFacade, children: () => [navItem] };

    let level = expand(detailsRouteOf(baseEntityRoutes([navItem])))[0];
    const depths: string[] = [];
    for (let depth = 0; depth < 4; depth++) {
      depths.push(level.path as string);
      level = expand(detailsRouteOf(expand(level)))[0];
    }

    expect(depths).toEqual(['app-nav-item', 'app-nav-item', 'app-nav-item', 'app-nav-item']);
  });
});
