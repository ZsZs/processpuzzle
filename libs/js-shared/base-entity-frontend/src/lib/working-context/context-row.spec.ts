import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { embeddedAggregateGuard } from '../base-entity-embedded/embedded-aggregate.guard';
import { BASE_ENTITY_FACADE_REGISTRY } from '../base-entity-facade/base-entity-facade-registry';
import { EntityRouteRegistry } from '../base-form-navigator/entity-route.registry';
import { BaseFormNavigatorSingletonStore } from '../base-form-navigator/base-form-navigator.store';
import { contextObjectGuard, CONTEXT_OBJECT_ENTITY_ROUTE_DATA_KEY } from './context-object.guard';
import { contextRowGuard } from './context-row.guard';
import { WorkingContextService } from './working-context.service';
import { WORKING_CONTEXT_ROUTE_DATA_KEY } from './working-context.url';

@Component({ selector: 'pp-view-stub', template: 'view' })
class ViewStubComponent {}

const RACES = [
  { id: 'r1', name: 'Spring Cup', laps: [{ name: 'L1', participants: [{ name: 'P1' }] }, { name: 'L2' }] },
  { id: 'r2', name: 'Summer Cup', laps: [{ name: 'L1' }] },
];

function embeddedAttr(attrName: string, linkedEntityType: string, referenceIdField?: string): BaseEntityAttrDescriptor {
  const attr = new BaseEntityAttrDescriptor(attrName, FormControlType.EMBEDDED_COMPONENTS);
  attr.linkedEntityType = linkedEntityType;
  if (referenceIdField) attr.referenceIdField = referenceIdField;
  return attr;
}

class RaceFacadeStub {
  readonly store = {
    clearCurrentEntity: vi.fn(),
    entities: signal<unknown[]>(RACES.slice(0, 1)),
    isLoading: () => false,
    loadById: (id: string) => RACES.find((race) => race.id === id),
    setCurrentEntity: vi.fn(),
    reload: vi.fn(async (id: string) => {
      const found = RACES.find((race) => race.id === id);
      if (found) this.store.entities.update((entities) => ((entities as Array<{ id: string }>).some((entity) => entity.id === id) ? entities : [...entities, found]));
      return found;
    }),
    load: vi.fn(),
  };
  readonly descriptor = new BaseEntityDescriptor({
    attrDescriptors: [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name', undefined, true), embeddedAttr('laps', 'Lap', 'name')],
    entityName: 'Race',
    canContextObject: true,
    store: this.store,
  });
}

class LapFacadeStub {
  readonly store = { entities: signal<unknown[]>([]), clearCurrentEntity: vi.fn() };
  readonly descriptor = new BaseEntityDescriptor({
    attrDescriptors: [embeddedAttr('participants', 'Participant', 'name')],
    entityName: 'Lap',
    componentParent: 'Race',
    isEmbedded: true,
    canContextObject: true,
    store: this.store,
  });
}

class ParticipantFacadeStub {
  readonly store = { entities: signal<unknown[]>([]), clearCurrentEntity: vi.fn() };
  readonly descriptor = new BaseEntityDescriptor({ attrDescriptors: [], entityName: 'Participant', componentParent: 'Lap', isEmbedded: true, store: this.store });
}

/** The routes `baseEntityRoutes` and `embeddedChildRoute` mount for a race whose laps are context rows, with stub screens. */
const ROUTES = [
  {
    path: 'races',
    data: { entityName: 'Race' },
    children: [
      { path: 'list', component: ViewStubComponent },
      {
        path: ':entityId',
        data: { [WORKING_CONTEXT_ROUTE_DATA_KEY]: 'race', [CONTEXT_OBJECT_ENTITY_ROUTE_DATA_KEY]: 'Race' },
        canActivate: [contextObjectGuard],
        children: [
          { path: '', pathMatch: 'full' as const, redirectTo: 'lap/list' },
          {
            path: 'lap',
            data: { entityName: 'Lap' },
            canActivate: [embeddedAggregateGuard],
            children: [
              { path: 'list', component: ViewStubComponent, canActivate: [embeddedAggregateGuard] },
              {
                path: ':entityId',
                data: { [WORKING_CONTEXT_ROUTE_DATA_KEY]: 'lap', [CONTEXT_OBJECT_ENTITY_ROUTE_DATA_KEY]: 'Lap' },
                canActivate: [contextRowGuard, embeddedAggregateGuard],
                children: [
                  { path: '', pathMatch: 'full' as const, redirectTo: 'participant/list' },
                  { path: 'replay', component: ViewStubComponent },
                  {
                    path: 'participant',
                    data: { entityName: 'Participant' },
                    canActivate: [embeddedAggregateGuard],
                    children: [{ path: 'list', component: ViewStubComponent, canActivate: [embeddedAggregateGuard] }],
                  },
                ],
              },
            ],
          },
        ],
      },
    ],
  },
];

describe('a context row: an embedded row picked inside its owner', () => {
  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter(ROUTES),
        provideTranslocoTesting({ translations: {} }),
        RaceFacadeStub,
        LapFacadeStub,
        ParticipantFacadeStub,
        { provide: BASE_ENTITY_FACADE_REGISTRY, useValue: { Race: RaceFacadeStub, Lap: LapFacadeStub, Participant: ParticipantFacadeStub } },
        { provide: MatDialog, useValue: { open: vi.fn(() => ({ afterClosed: () => of(true) })) } },
      ],
    });
    TestBed.inject(EntityRouteRegistry).scan();
  });

  const url = () => TestBed.inject(Router).url;
  const service = () => TestBed.inject(WorkingContextService);

  it('makes the row in the URL a context below the race, read from the race\'s payload', async () => {
    await RouterTestingHarness.create('/races/r1/lap/L1/participant/list');

    expect(url()).toBe('/races/r1/lap/L1/participant/list');
    expect(service().active().map((context) => context.name)).toEqual(['race', 'lap']);
    expect(service().current('lap')).toMatchObject({ id: 'L1', entity: { name: 'L1' } });
    expect(service().definitionOf('lap')).toMatchObject({ entityName: 'Lap', aggregate: true, row: true, parent: 'race' });
  });

  it('switches the lap on a feature page, replacing only the lap segment', async () => {
    await RouterTestingHarness.create('/races/r1/lap/L1/replay');

    await service().select('lap', 'L2');

    expect(url()).toBe('/races/r1/lap/L2/replay');
    expect(service().active().map((context) => context.name)).toEqual(['race', 'lap']);
  });

  it('remembers the row per owner', async () => {
    await RouterTestingHarness.create('/races/r1/lap/L2/participant/list');

    expect(service().lastId('lap', 'r1')).toBe('L2');
    expect(service().lastId('lap', 'r2')).toBeUndefined();
  });

  it('lands a bare row on the first of its parts', async () => {
    await RouterTestingHarness.create('/races/r1/lap/L1');

    expect(url()).toBe('/races/r1/lap/L1/participant/list');
  });

  it('resolves "unknown" to the row last picked in this race', async () => {
    service().ensureContextRow('Lap', 'Race');
    service().remember('lap', 'L2', 'r1');

    await RouterTestingHarness.create('/races/r1/lap/unknown/participant/list');

    expect(url()).toBe('/races/r1/lap/L2/participant/list');
  });

  it('sends "unknown" with nothing remembered to the lap list, and continues once a lap is chosen', async () => {
    await RouterTestingHarness.create('/races/r1/lap/unknown/participant/list');

    expect(url()).toBe('/races/r1/lap/list');
    expect(service().pendingTarget('lap')).toBe('/races/r1/lap/unknown/participant/list');
    expect(service().candidates('lap').map((candidate) => candidate.id)).toEqual(['L1', 'L2']);

    expect(await service().select('lap', 'L2')).toBe(true);

    expect(url()).toBe('/races/r1/lap/L2/participant/list');
    expect(service().pendingTarget('lap')).toBeUndefined();
  });

  it('does not offer a remembered row that is gone from the race', async () => {
    service().ensureContextRow('Lap', 'Race');
    service().remember('lap', 'L9', 'r1');

    await RouterTestingHarness.create('/races/r1/lap/unknown/participant/list');

    expect(url()).toBe('/races/r1/lap/list');
  });

  it('keeps the kind of part when another row is picked', async () => {
    await RouterTestingHarness.create('/races/r1/lap/L1/participant/list');

    expect(await service().select('lap', 'L2')).toBe(true);

    expect(url()).toBe('/races/r1/lap/L2/participant/list');
    expect(service().current('lap')?.id).toBe('L2');
  });

  it('drops the row when another race is picked, since the row belonged to the race being left', async () => {
    await RouterTestingHarness.create('/races/r1/lap/L1/participant/list');

    expect(await service().select('race', 'r2')).toBe(true);

    expect(url()).toBe('/races/r2/lap/list');
    expect(service().current('lap')).toBeUndefined();
  });

  it('clears the row, leaving the race', async () => {
    await RouterTestingHarness.create('/races/r1/lap/L1/participant/list');

    expect(await service().clear('lap')).toBe(true);

    expect(service().lastId('lap', 'r1')).toBeUndefined();
    expect(url()).toBe('/races/r1/lap/list');
  });

  it('offers only the rows of the active owner', async () => {
    await RouterTestingHarness.create('/races/r2/lap/L1/participant/list');

    expect(service().candidates('lap').map((candidate) => candidate.id)).toEqual(['L1']);
    expect(service().recent('lap', 'r2')).toEqual(['L1']);
    expect(service().recent('lap', 'r1')).toEqual([]);
  });

  describe('a routing request through a race to its lap', () => {
    const LAP_URL = '/race/unknown/lap/unknown/participant/list';

    beforeEach(() => {
      service().ensureAggregate('Race');
      service().ensureContextRow('Lap', 'Race');
    });

    it('fills the lap from the one remembered for the race chosen, and goes straight to the target', async () => {
      service().remember('race', 'r1');
      service().remember('lap', 'L2', 'r1');
      TestBed.inject(BaseFormNavigatorSingletonStore).beginRoutingRequest(LAP_URL);

      expect(await service().resolveRememberedRequest()).toBe('/race/r1/lap/L2/participant/list');
      expect(TestBed.inject(BaseFormNavigatorSingletonStore).routingRequest()?.chosen.map(({ id }) => id)).toEqual(['r1', 'L2']);
    });

    it('does not use a lap remembered for another race, and stops at the lap list of the race chosen', async () => {
      service().remember('race', 'r1');
      service().remember('lap', 'L1', 'r2');
      TestBed.inject(BaseFormNavigatorSingletonStore).beginRoutingRequest(LAP_URL);

      expect(await service().resolveRememberedRequest()).toBe('/race/r1/lap/list');
      expect(service().lastId('lap', 'r1')).toBeUndefined();
      expect(TestBed.inject(BaseFormNavigatorSingletonStore).routingRequest()?.chosen.map(({ id }) => id)).toEqual(['r1']);
    });

    it('forgets a remembered lap the race no longer has, and asks for the lap', async () => {
      service().remember('race', 'r1');
      service().remember('lap', 'L9', 'r1');
      TestBed.inject(BaseFormNavigatorSingletonStore).beginRoutingRequest(LAP_URL);

      expect(await service().resolveRememberedRequest()).toBe('/race/r1/lap/list');
      expect(service().lastId('lap', 'r1')).toBeUndefined();
    });
  });
});
