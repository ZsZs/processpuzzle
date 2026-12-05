import { describe, expect, it, vi } from 'vitest';
import { Route } from '@angular/router';
// eslint-disable-next-line @nx/enforce-module-boundaries
import { ENTITY_NAME_ROUTE_DATA_KEY, snakeCaseName } from '@processpuzzle/base-entity';
import { appRoutes } from './app.routes';
import { TestBed } from '@angular/core/testing';
// eslint-disable-next-line @nx/enforce-module-boundaries
import { AUTHENTICATION_SERVICE } from '@processpuzzle/auth';
import { BASE_APP_ROUTES } from '@processpuzzle/base-app';
import { BaseCalendarComponent } from './content/base-calendar/base-calendar.component';
import { OverviewComponent as CalendarOverviewComponent } from './content/base-calendar/overview.component';
import { BaseReplayComponent } from './content/base-replay/base-replay.component';
import { OverviewComponent as ReplayOverviewComponent } from './content/base-replay/overview.component';
import { SamplesComponent as ReplaySamplesComponent } from './content/base-replay/samples.component';
import { SamplesComponent as CalendarSamplesComponent } from './content/base-calendar/samples.component';

/**
 * Guards the one thing about mounting a metadata-defined entity that fails *silently*.
 *
 * `readEmbeddedBreadcrumb` opens a breadcrumb level when it meets the route that **declares** the entity
 * name, and takes that level's `baseUrl` from the URL accumulated up to that point. Every sibling URL —
 * the Details link on the Name column, the Details tab, Cancel — is built as
 * `baseUrl + '/' + snakeCaseName(entityName) + …`. So the name has to sit on the route contributing the
 * entity's own segment: one route too deep and `baseUrl` already contains that segment, every URL built on
 * it doubles it, and the navigation matches no route and does nothing at all. No error, no console warning.
 */
describe('appRoutes — entity screen mount points', () => {
  const childrenOf = (path: string, ...rest: string[]): Route[] => {
    let routes: Route[] = appRoutes;
    for (const segment of [path, ...rest]) {
      const route = routes.find((candidate) => candidate.path === segment);
      if (!route) throw new Error(`no route '${segment}' among [${routes.map((candidate) => candidate.path).join(', ')}]`);
      routes = route.children ?? [];
    }
    return routes;
  };

  const mountedEntities = (...path: [string, ...string[]]): Array<{ path: string | undefined; entityName: unknown }> =>
    childrenOf(...path)
      // A path-less mount contributes no segment of its own — the Context Object sample's routes carry their own entity names.
      .filter((route) => route.loadChildren !== undefined && route.path !== '')
      .map((route) => ({ path: route.path, entityName: route.data?.[ENTITY_NAME_ROUTE_DATA_KEY] }));

  it.each([
    ['base-rule', ['base-rule', 'samples'] as [string, string]],
    ['base-entity', ['base-entity', 'samples'] as [string, string]],
  ])('%s samples declare the entity name on the segment-contributing route', (_label, path) => {
    const mounts = mountedEntities(...path);

    expect(mounts.length).toBeGreaterThan(0);
    for (const mount of mounts) {
      expect(mount.entityName, `route '${mount.path}' mounts generated screens but declares no ${ENTITY_NAME_ROUTE_DATA_KEY}`).toEqual(expect.any(String));
      // The segment and the name have to agree too: the navigator snake-cases the name to build the URL,
      // so a route mounted at anything else is a link that resolves nowhere.
      expect(mount.path).toBe(snakeCaseName(mount.entityName as string));
    }
  });

  it('mounts both rule samples', () => {
    expect(mountedEntities('base-rule', 'samples').map((mount) => mount.entityName)).toEqual(['Order', 'Special Order']);
  });

  it('opens app definitions by default while preserving their authoring routes', () => {
    expect(childrenOf('base-app', 'samples')).toEqual([
      { path: '', pathMatch: 'full', redirectTo: 'app-definition' },
      ...BASE_APP_ROUTES,
    ]);
  });

  it('exposes every primary feature as a titled navigation route', () => {
    expect(appRoutes.filter((route) => route.title).map((route) => route.path)).toEqual([
      'home', 'util', 'test-util', 'widgets', 'auth-lib', 'base-entity', 'base-rule', 'base-document', 'base-state', 'base-event', 'base-chat', 'base-replay', 'base-calendar', 'base-calculation', 'base-release', 'base-workflow', 'base-ai', 'base-starter', 'base-app', 'ci-cd',
    ]);
  });

  it('authenticates before rendering home', async () => {
    const authenticate = vi.fn().mockResolvedValue(undefined);
    TestBed.configureTestingModule({ providers: [{ provide: AUTHENTICATION_SERVICE, useValue: { authenticate } }] });
    const home = appRoutes.find((route) => route.path === 'home');

    await TestBed.runInInjectionContext(() => home?.resolve?.['auth']?.());

    expect(authenticate).toHaveBeenCalledOnce();
  });
});

describe('appRoutes — the Base Calendar page', () => {
  const page = appRoutes.find((route) => route.path === 'base-calendar') as Route;
  const load = (route: Route | undefined) => (route?.loadComponent as () => Promise<unknown>)();
  const tab = (path: string) => page.children?.find((route) => route.path === path);

  it('loads the page and both of its tabs lazily, so FullCalendar stays out of the initial bundle', async () => {
    expect(await load(page)).toBe(BaseCalendarComponent);
    expect(await load(tab('overview'))).toBe(CalendarOverviewComponent);
    expect(await load(tab('samples'))).toBe(CalendarSamplesComponent);
  });

  it('opens on the overview', () => {
    expect(tab('')).toMatchObject({ pathMatch: 'full', redirectTo: 'overview' });
  });

  it('is titled and carries the icon and menu key of the navigation', () => {
    expect(page.title).toBe('ProcessPuzzle Testbed - Base Calendar');
    expect(page.data).toEqual({ icon: 'calendar_month', menuTitle: 'base-calendar' });
  });
});

describe('appRoutes — the Base Replay page', () => {
  const page = appRoutes.find((route) => route.path === 'base-replay') as Route;
  const load = (route: Route | undefined) => (route?.loadComponent as () => Promise<unknown>)();
  const tab = (path: string) => page.children?.find((route) => route.path === path);

  it('loads the page and both of its tabs lazily, so the replay renderer stays out of the initial bundle', async () => {
    expect(await load(page)).toBe(BaseReplayComponent);
    expect(await load(tab('overview'))).toBe(ReplayOverviewComponent);
    expect(await load(tab('samples'))).toBe(ReplaySamplesComponent);
  });

  it('opens on the overview', () => {
    expect(tab('')).toMatchObject({ pathMatch: 'full', redirectTo: 'overview' });
  });

  it('is titled and carries the icon and menu key of the navigation', () => {
    expect(page.title).toBe('ProcessPuzzle Testbed - Base Replay');
    expect(page.data).toMatchObject({ icon: 'play_circle', menuTitle: 'base-replay' });
  });
});
