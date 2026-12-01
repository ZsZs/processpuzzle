import { InjectionToken, Provider, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { BASE_ENTITY_FACADE_REGISTRY } from '../base-entity-facade/base-entity-facade-registry';
import { EmbeddedAggregateAccessor, ResolvedEmbeddedAggregate } from './embedded-aggregate.accessor';

const aggregate = {
  id: '1',
  embeddedComponents: [{ id: 'embedded_1_1', embeddedDetails: [{ id: 'detail_a' }] }, { id: 'embedded_1_2' }],
};

function embeddedAttr(attrName: string, linkedEntityType: string): BaseEntityAttrDescriptor {
  const attr = new BaseEntityAttrDescriptor(attrName, FormControlType.EMBEDDED_COMPONENTS);
  attr.linkedEntityType = linkedEntityType;
  return attr;
}

/**
 * Builds the snapshot chain the router would have produced, `data` and `params` inheritance included: `data`
 * is the inherited merge on every snapshot, while `routeConfig.data` carries only what a route declares —
 * which is what `readEmbeddedBreadcrumb` counts a level from.
 */
function routerStateFor(levels: Array<{ entityName: string; entityId?: string }>): Router {
  const root = { data: {}, params: {}, parent: null, firstChild: null } as unknown as ActivatedRouteSnapshot;
  let deepest = root;

  let params: Record<string, string> = {};
  let data: Record<string, string> = {};
  for (const level of levels) {
    data = { ...data, entityName: level.entityName };
    const declared = { entityName: level.entityName };
    const container = { data, params, parent: deepest, firstChild: null, routeConfig: { path: 'container', data: declared } } as unknown as ActivatedRouteSnapshot;
    Reflect.set(deepest, 'firstChild', container);
    deepest = container;
    if (level.entityId !== undefined) {
      params = { ...params, entityId: level.entityId };
      // Declares no name of its own — it only inherits its container's.
      const details = { data, params, parent: container, firstChild: null, routeConfig: { path: ':entityId/details' } } as unknown as ActivatedRouteSnapshot;
      Reflect.set(container, 'firstChild', details);
      deepest = details;
    }
  }

  return { routerState: { snapshot: { root } } } as unknown as Router;
}

function setupAccessor(levels: Array<{ entityName: string; entityId?: string }>, { rootLoaded = true } = {}) {
  const rootStore = {
    loadById: vi.fn((id: string) => (rootLoaded && id === '1' ? aggregate : undefined)),
    currentEntity: signal(rootLoaded ? aggregate : undefined),
    update: vi.fn((entity: unknown) => Promise.resolve(entity)),
    stage: vi.fn(),
    error: signal<string | undefined>(undefined),
  };
  const rootFacade = new InjectionToken<unknown>('ROOT_FACADE');

  const descriptors: Record<string, BaseEntityDescriptor> = {
    'Test Entity': new BaseEntityDescriptor({ entityName: 'Test Entity', attrDescriptors: [embeddedAttr('embeddedComponents', 'Embedded Component')] }),
    'Embedded Component': new BaseEntityDescriptor({
      entityName: 'Embedded Component',
      attrDescriptors: [embeddedAttr('embeddedDetails', 'Embedded Detail')],
      componentParent: 'Test Entity',
      isEmbedded: true,
    }),
    'Embedded Detail': new BaseEntityDescriptor({ entityName: 'Embedded Detail', attrDescriptors: [], componentParent: 'Embedded Component', isEmbedded: true }),
  };

  const facadeTokens: Record<string, InjectionToken<unknown>> = { 'Test Entity': rootFacade };
  const providers: Provider[] = [
    { provide: Router, useValue: routerStateFor(levels) },
    { provide: rootFacade, useValue: { descriptor: descriptors['Test Entity'], store: rootStore } },
  ];
  for (const entityName of ['Embedded Component', 'Embedded Detail']) {
    const token = new InjectionToken<unknown>(entityName);
    facadeTokens[entityName] = token;
    providers.push({ provide: token, useValue: { descriptor: descriptors[entityName], store: {} } });
  }
  providers.push({ provide: BASE_ENTITY_FACADE_REGISTRY, useValue: facadeTokens });

  TestBed.resetTestingModule();
  TestBed.configureTestingModule({ providers });
  return { accessor: TestBed.inject(EmbeddedAggregateAccessor), rootStore };
}

describe('EmbeddedAggregateAccessor', () => {
  it('resolves the child of the entity whose form is open', () => {
    const { accessor } = setupAccessor([
      { entityName: 'Test Entity', entityId: '1' },
      { entityName: 'Embedded Component', entityId: 'embedded_1_1' },
    ]);

    expect(accessor.resolve('Embedded Component')?.context).toMatchObject({ rootEntityName: 'Test Entity', rootId: '1', path: [], attrName: 'embeddedComponents' });
  });

  /**
   * A nested attribute is listed on its owner's form, so the deepest active route is still the owner's — the
   * level being asked about has to be appended. This is what lets one form host the list of the next level.
   */
  it('appends the level being asked about when no route for it is active yet', () => {
    const { accessor } = setupAccessor([
      { entityName: 'Test Entity', entityId: '1' },
      { entityName: 'Embedded Component', entityId: 'embedded_1_1' },
    ]);

    expect(accessor.resolve('Embedded Detail')?.context).toMatchObject({ path: [{ attrName: 'embeddedComponents', index: 0 }], attrName: 'embeddedDetails' });
  });

  it('truncates the chain at the level being asked about when a deeper route is active', () => {
    const { accessor } = setupAccessor([
      { entityName: 'Test Entity', entityId: '1' },
      { entityName: 'Embedded Component', entityId: 'embedded_1_2' },
      { entityName: 'Embedded Detail', entityId: 'detail_a' },
    ]);

    expect(accessor.resolve('Embedded Component')?.context).toMatchObject({ path: [], attrName: 'embeddedComponents' });
  });

  it('resolves nothing when no aggregate is open', () => {
    const { accessor } = setupAccessor([{ entityName: 'Test Entity', entityId: '1' }]);

    expect(accessor.resolve('Embedded Component')).toBeDefined();
    expect(accessor.resolve('Test Entity')).toBeUndefined();
  });

  it('resolves nothing while the containing document has not loaded', () => {
    const { accessor } = setupAccessor([{ entityName: 'Test Entity', entityId: '1' }, { entityName: 'Embedded Component' }], { rootLoaded: false });

    expect(accessor.resolve('Embedded Component')).toBeUndefined();
  });

  /**
   * Staged, not persisted: a rule spanning the document — an order's total against its lines — would refuse
   * every intermediate step of building it. The owner's Save persists the finished document.
   */
  it('stages an embedded write in the containing document without persisting it', () => {
    const { accessor, rootStore } = setupAccessor([
      { entityName: 'Test Entity', entityId: '1' },
      { entityName: 'Embedded Component', entityId: 'embedded_1_1' },
    ]);
    const resolved = accessor.resolve('Embedded Component');
    expect(resolved).toBeDefined();

    accessor.stageRoot(resolved as ResolvedEmbeddedAggregate, { id: '1', embeddedComponents: [] });

    expect(rootStore.stage).toHaveBeenCalledWith({ id: '1', embeddedComponents: [] });
    expect(rootStore.update).not.toHaveBeenCalled();
  });
});

/**
 * The designer's sidenav: an app's nav items sit under the app, and a nav item's `children` hold more nav items.
 * `Nav Item` is therefore a child of itself, which is the case the accessor's "innermost occurrence" rule has to
 * get right: the Children list of an open item is its own children, not the siblings it was listed with.
 */
describe('EmbeddedAggregateAccessor with a child type that nests in itself', () => {
  const navAggregate = {
    id: '1',
    navItems: [{ id: 'nav-home' }, { id: 'nav-sailrc', children: [] }, { id: 'nav-inventory' }],
  };

  function setupNavAccessor(levels: Array<{ entityName: string; entityId?: string }>) {
    const rootStore = {
      loadById: vi.fn((id: string) => (id === '1' ? navAggregate : undefined)),
      currentEntity: signal(navAggregate),
      update: vi.fn((entity: unknown) => Promise.resolve(entity)),
      stage: vi.fn(),
      error: signal<string | undefined>(undefined),
    };
    const rootFacade = new InjectionToken<unknown>('APP_DEFINITION_FACADE');
    const navFacade = new InjectionToken<unknown>('NAV_ITEM_FACADE');

    const descriptors: Record<string, BaseEntityDescriptor> = {
      'App Definition': new BaseEntityDescriptor({ entityName: 'App Definition', attrDescriptors: [embeddedAttr('navItems', 'Nav Item')] }),
      'Nav Item': new BaseEntityDescriptor({
        entityName: 'Nav Item',
        attrDescriptors: [embeddedAttr('children', 'Nav Item')],
        componentParent: ['App Definition', 'Nav Item'],
        isEmbedded: true,
      }),
    };

    const providers: Provider[] = [
      { provide: Router, useValue: routerStateFor(levels) },
      { provide: rootFacade, useValue: { descriptor: descriptors['App Definition'], store: rootStore } },
      { provide: navFacade, useValue: { descriptor: descriptors['Nav Item'], store: {} } },
      { provide: BASE_ENTITY_FACADE_REGISTRY, useValue: { 'App Definition': rootFacade, 'Nav Item': navFacade } },
    ];

    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers });
    return { accessor: TestBed.inject(EmbeddedAggregateAccessor), rootStore };
  }

  it('lists the children of the open nav item rather than its siblings', () => {
    const { accessor } = setupNavAccessor([
      { entityName: 'App Definition', entityId: '1' },
      { entityName: 'Nav Item', entityId: 'nav-sailrc' },
    ]);

    expect(accessor.resolve('Nav Item')?.context).toMatchObject({
      rootEntityName: 'App Definition',
      attrName: 'children',
      entityName: 'Nav Item',
      path: [{ attrName: 'navItems', index: 1 }],
    });
  });
});
