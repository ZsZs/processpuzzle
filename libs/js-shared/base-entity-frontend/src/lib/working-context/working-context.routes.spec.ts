import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Route, Router, RouterStateSnapshot, UrlSegment } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { BaseEntityFacade } from '../base-entity-facade/base-entity-facade';
import { EntityRouteRegistry } from '../base-form-navigator/entity-route.registry';
import { chooseFromListGuard, workingContextRoutes } from './working-context.routes';
import { WorkingContextService } from './working-context.service';

@Component({ selector: 'pp-view-stub', template: 'view' })
class ViewStubComponent {}

abstract class ZoneFacadeToken extends BaseEntityFacade<never> {}

const segments = (...paths: string[]) => paths.map((path) => ({ path }) as UrlSegment);
const canMatch = (route: Route, ...paths: string[]) => (route.canMatch?.[0] as unknown as (route: Route, segments: UrlSegment[]) => boolean)(route, segments(...paths));

describe('workingContextRoutes — the aggregate of the context', () => {
  const views = [{ path: 'zones', component: ViewStubComponent }];
  const aggregate = { entityName: 'Warehouse', embeddedChildren: [{ entityName: 'Zone', facade: ZoneFacadeToken as never }] };

  it("makes the context's route a level of the entity chain, by naming its entity", () => {
    const [withEntity] = workingContextRoutes('warehouse', views, aggregate);

    expect(withEntity.data).toEqual({ workingContext: 'warehouse', entityName: 'Warehouse' });
  });

  it('leaves the route without an entity name when it has none to give, as before', () => {
    const [plain] = workingContextRoutes('warehouse', views);

    expect(plain.data).toEqual({ workingContext: 'warehouse' });
  });

  it('mounts the embedded child branches next to the views, the screens of the rows below the context', () => {
    const [withEntity] = workingContextRoutes('warehouse', views, aggregate);

    expect((withEntity.children ?? []).map((child) => child.path)).toEqual(['', 'zones', 'zone']);
    const branch = withEntity.children?.find((child) => child.path === 'zone');
    expect(branch?.data).toMatchObject({ entityName: 'Zone', embeddedEntity: true });
  });

  it('does not take the name of an embedded branch for the id of a context', () => {
    const [withEntity] = workingContextRoutes('warehouse', views, aggregate);

    expect(canMatch(withEntity, 'ctx', 'warehouse', 'zone')).toBe(false);
    expect(canMatch(withEntity, 'ctx', 'warehouse', 'zones')).toBe(false);
    expect(canMatch(withEntity, 'ctx', 'warehouse', 'W1')).toBe(true);
  });

  it('lands on the first view, not on an embedded branch', () => {
    const [withEntity] = workingContextRoutes('warehouse', views, aggregate);

    expect(withEntity.children?.[0]).toMatchObject({ path: '', redirectTo: 'zones' });
  });
});

describe('chooseFromListGuard — a context view opened without a context', () => {
  const routeOf = (name: string) => ({ routeConfig: { data: { workingContext: name } } }) as unknown as ActivatedRouteSnapshot;
  const stateAt = (url: string) => ({ url }) as RouterStateSnapshot;

  function setUp(options: { entityName?: string; list?: string }) {
    const service = { definitionOf: vi.fn(() => (options.entityName ? { name: 'race', entityName: options.entityName } : undefined)), rememberTarget: vi.fn() };
    const router = { parseUrl: vi.fn((url: string) => ({ url }) as never) };
    const entityRoutes = { listPath: vi.fn(() => options.list) };
    TestBed.configureTestingModule({
      providers: [
        { provide: WorkingContextService, useValue: service },
        { provide: Router, useValue: router },
        { provide: EntityRouteRegistry, useValue: entityRoutes },
      ],
    });
    return { service, router };
  }

  it('sends the user to the list of the context entity, remembering the view asked for', () => {
    const { service, router } = setUp({ entityName: 'Race', list: '/race-control/race/list' });

    const result = TestBed.runInInjectionContext(() => chooseFromListGuard(routeOf('race'), stateAt('/race-control/ctx/race/registration/list?x=1')));

    expect(service.rememberTarget).toHaveBeenCalledWith('race', '/race-control/ctx/race/registration/list');
    expect(router.parseUrl).toHaveBeenCalledWith('/race-control/race/list');
    expect(result).toEqual({ url: '/race-control/race/list' });
  });

  it('keeps the empty state when the entity has no list to go to', () => {
    const { service } = setUp({ entityName: 'Race', list: undefined });

    const result = TestBed.runInInjectionContext(() => chooseFromListGuard(routeOf('race'), stateAt('/race-control/ctx/race/registration')));

    expect(result).toBe(true);
    expect(service.rememberTarget).not.toHaveBeenCalled();
  });
});
