import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { InjectionToken } from '@angular/core';
import { OrganizationExchangeRates } from '../base-form/fundamental-types/organization-exchange-rates';
import { OrganizationUnitCatalog } from '../base-form/fundamental-types/organization-unit-catalog';
import { TestBed } from '@angular/core/testing';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { beforeEach, describe, expect, it } from 'vitest';
import { FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { BASE_ENTITY_FACADE_REGISTRY } from '../base-entity-facade/base-entity-facade-registry';
import { DynamicEntityRegistry } from '../base-entity-definition/dynamic-entity.registry';
import { EntityScreenResolver } from './entity-screens.resolver';
import { ENTITY_TAB_CONTRIBUTORS, type EntityTabContributor } from './entity-tab-contributor';
import { EntityDefinition } from '../base-entity-definition/entity-definition';
import { ORDER_DEFINITION, ORDER_LINE_DEFINITION, TEST_ENTITY_DEFINITIONS } from '../base-entity-definition/test-entity-definition';
import { FlexboxDescriptor, FlexDirection } from '../base-entity/flexboxDescriptor';
import { ENTITY_STATE_CONTROL, type EntityStateControl } from '../base-form/state/entity-state-control';
import { ENTITY_CALCULATED_CONTROL, type EntityCalculatedControl } from '../base-form/calculated/entity-calculated-control';
import { ENTITY_READ_ONLY_ATTRIBUTES } from '../base-form/read-only/entity-read-only-attributes';

const ENTITY_DEFINITIONS_URL = 'http://localhost:8080/organizations/acme/entity-definitions?page=0&size=200';

/** A compile-time facade, in the shape `BASE_ENTITY_FACADE_REGISTRY` points at. */
function facadeOf(descriptor: BaseEntityDescriptor) {
  return { descriptor, store: { entities: () => [] } };
}

function compiledDescriptor(entityName: string, embeddedChildName?: string): BaseEntityDescriptor {
  const attrDescriptors: BaseEntityAttrDescriptor[] = [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name', undefined, true)];
  if (embeddedChildName) {
    const embedded = new BaseEntityAttrDescriptor('parts', FormControlType.EMBEDDED_COMPONENTS, 'Parts');
    embedded.linkedEntityType = embeddedChildName;
    attrDescriptors.push(embedded);
  }
  return new BaseEntityDescriptor({ entityName, entityTitle: entityName, attrDescriptors });
}

describe('EntityScreenResolver', () => {
  let controller: HttpTestingController;

  function setup(facadeProviders: Array<Record<string, unknown>> = [], facadeRegistry: Record<string, unknown> = {}) {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: OrganizationUnitCatalog, useValue: { ensureLoaded: () => Promise.resolve(), invalidate: () => undefined } },
        { provide: OrganizationExchangeRates, useValue: { ensureLoaded: () => Promise.resolve(), invalidate: () => undefined } },
        { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { ENTITY_SERVICE_ROOT: 'http://localhost:8080/organizations/acme' } } },
        { provide: BASE_ENTITY_FACADE_REGISTRY, useValue: facadeRegistry },
        ...(facadeProviders as never[]),
      ],
    });
    controller = TestBed.inject(HttpTestingController);
    return TestBed.inject(EntityScreenResolver);
  }

  /** Definitions are flushed while `resolve` awaits them; a compile-time hit never asks for them. */
  async function resolve(resolver: EntityScreenResolver, entityName: string, definitions: EntityDefinition[] = TEST_ENTITY_DEFINITIONS) {
    const resolving = resolver.resolve(entityName);
    controller.match(ENTITY_DEFINITIONS_URL).forEach((request) => request.flush({ content: definitions }));
    return resolving;
  }

  beforeEach(() => {
    TestBed.resetTestingModule();
  });

  describe('for an entity that exists only as metadata', () => {
    it('synthesizes the descriptor and the branch of its embedded child', async () => {
      const screens = await resolve(setup(), 'Order');

      expect(screens?.descriptor.entityName).toBe('Order');
      expect(screens?.embeddedChildren.map((child) => child.entityName)).toEqual(['Order Line']);
    });

    it('gives the embedded branch the facade token the child was built with, so its routes get its store', async () => {
      const screens = await resolve(setup(), 'Order');
      const facadeToken = screens?.embeddedChildren[0].facade;
      expect(facadeToken).toBeDefined();

      const facade = facadeToken ? TestBed.inject(facadeToken) : undefined;
      expect(facade?.entityName).toBe('Order Line');
    });

    it('answers undefined for a name nothing knows, which is what leaves the route a leaf', async () => {
      expect(await resolve(setup(), 'Nowhere')).toBeUndefined();
      expect(await setup().resolve(undefined)).toBeUndefined();
    });
  });

  describe('for a compiled-in entity', () => {
    it('resolves through the registered facade without fetching any definitions', async () => {
      const descriptor = compiledDescriptor('Test Entity');
      const facadeToken = new InjectionToken<unknown>('TEST_ENTITY_FACADE');
      const resolver = setup([{ provide: facadeToken, useValue: facadeOf(descriptor) }], { 'Test Entity': facadeToken });

      expect((await resolver.resolve('Test Entity'))?.descriptor).toBe(descriptor);
      controller.verify();
    });

    it('derives the embedded branches from the descriptor, so a compiled aggregate mounts the same way', async () => {
      const childToken = new InjectionToken<unknown>('EMBEDDED_FACADE');
      const parentToken = new InjectionToken<unknown>('PARENT_FACADE');
      const resolver = setup(
        [
          { provide: parentToken, useValue: facadeOf(compiledDescriptor('Parent', 'Child')) },
          { provide: childToken, useValue: facadeOf(compiledDescriptor('Child')) },
        ],
        { Parent: parentToken, Child: childToken },
      );

      const screens = await resolver.resolve('Parent');

      expect(screens?.embeddedChildren).toHaveLength(1);
      expect(screens?.embeddedChildren[0].entityName).toBe('Child');
      expect(screens?.embeddedChildren[0].facade).toBe(childToken);
      expect(screens?.embeddedChildren[0].children?.()).toEqual([]);
    });

    /**
     * A registration is the host application's explicit decision — it may carry extra tabs or a hand-tuned
     * layout a synthesized descriptor cannot know about — so a definition of the same name does not win.
     */
    it('wins over a definition of the same name', async () => {
      const descriptor = compiledDescriptor('Order');
      const facadeToken = new InjectionToken<unknown>('ORDER_FACADE');
      const resolver = setup([{ provide: facadeToken, useValue: facadeOf(descriptor) }], { Order: facadeToken });

      expect((await resolver.resolve('Order'))?.descriptor).toBe(descriptor);
      controller.verify();
    });
  });

  describe('extra tabs', () => {
    const machineTab = { segment: 'state-machine', i18nKey: 'base_state.entity_state_machine.tab', component: class {} };

    /** A contributor in the shape a feature library registers, answering for one entity name only. */
    function contributorFor(entityName: string, tab = machineTab): EntityTabContributor {
      return { tabsFor: (descriptor) => (descriptor.entityName === entityName ? [tab] : []) };
    }

    function setupWithContributors(contributors: EntityTabContributor[], facadeProviders: Array<Record<string, unknown>> = [], facadeRegistry: Record<string, unknown> = {}) {
      return setup([...facadeProviders, ...contributors.map((contributor) => ({ provide: ENTITY_TAB_CONTRIBUTORS, useValue: contributor, multi: true }))], facadeRegistry);
    }

    it('offers a contributed tab on a metadata-defined entity the contributor recognizes', async () => {
      const screens = await resolve(setupWithContributors([contributorFor('Order')]), 'Order');

      expect(screens?.extraTabs.map((tab) => tab.segment)).toEqual(['state-machine']);
      // Written back onto the descriptor too, because that is what the tab bar renders the links from.
      expect(screens?.descriptor.extraTabs.map((tab) => tab.segment)).toEqual(['state-machine']);
    });

    it('leaves an entity no contributor recognizes without extra tabs', async () => {
      const screens = await resolve(setupWithContributors([contributorFor('Order')]), 'Order Line');

      expect(screens?.extraTabs).toEqual([]);
    });

    /** A feature's own screens keep the order it declared them in; a contribution is an addition. */
    it("appends after the descriptor's own tabs rather than replacing them", async () => {
      const ownTab = { segment: 'modeler', i18nKey: 'own.tab', component: class {} };
      const descriptor = compiledDescriptor('Test Entity');
      descriptor.extraTabs = [ownTab];
      const facadeToken = new InjectionToken<unknown>('TEST_ENTITY_FACADE');
      const resolver = setupWithContributors([contributorFor('Test Entity')], [{ provide: facadeToken, useValue: facadeOf(descriptor) }], { 'Test Entity': facadeToken });

      const screens = await resolver.resolve('Test Entity');

      expect(screens?.extraTabs.map((tab) => tab.segment)).toEqual(['modeler', 'state-machine']);
    });

    /**
     * A compile-time descriptor is a singleton, so resolving the same entity twice asks the contributors
     * twice. Stacking the tab up would render two identical links and mount two identical routes.
     */
    it('does not duplicate a tab when the same descriptor is resolved again', async () => {
      const descriptor = compiledDescriptor('Test Entity');
      const facadeToken = new InjectionToken<unknown>('TEST_ENTITY_FACADE');
      const resolver = setupWithContributors([contributorFor('Test Entity')], [{ provide: facadeToken, useValue: facadeOf(descriptor) }], { 'Test Entity': facadeToken });

      await resolver.resolve('Test Entity');
      const screens = await resolver.resolve('Test Entity');

      expect(screens?.extraTabs.map((tab) => tab.segment)).toEqual(['state-machine']);
      expect(descriptor.extraTabs).toHaveLength(1);
    });

    /** An optional feature that cannot make up its mind must not cost the entity its List and Details. */
    it('keeps the other contributors when one throws', async () => {
      const failing: EntityTabContributor = {
        tabsFor: () => {
          throw new Error('base-state is unreachable');
        },
      };
      const screens = await resolve(setupWithContributors([failing, contributorFor('Order')]), 'Order');

      expect(screens?.extraTabs.map((tab) => tab.segment)).toEqual(['state-machine']);
    });
  });

  describe('state attribute', () => {
    function governedDescriptor(): BaseEntityDescriptor {
      const status = new BaseEntityAttrDescriptor('status', FormControlType.TEXT_BOX, 'Status');
      const nestedState = new BaseEntityAttrDescriptor('phase', FormControlType.DROPDOWN, 'Phase');
      const flexbox = new FlexboxDescriptor([nestedState], FlexDirection.ROW);
      return new BaseEntityDescriptor({ entityName: 'Test Entity', entityTitle: 'Test Entity', attrDescriptors: [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name'), status, flexbox] });
    }

    function attrOf(descriptor: BaseEntityDescriptor, attrName: string) {
      const top = descriptor.attrDescriptors.find((candidate) => candidate instanceof BaseEntityAttrDescriptor && candidate.attrName === attrName);
      if (top) return top;
      const flexbox = descriptor.attrDescriptors.find((candidate) => candidate instanceof FlexboxDescriptor) as FlexboxDescriptor;
      return flexbox.attrDescriptors.find((candidate) => (candidate as BaseEntityAttrDescriptor).attrName === attrName);
    }

    function setupWithStateControl(descriptor: BaseEntityDescriptor, stateControl?: EntityStateControl) {
      const facadeToken = new InjectionToken<unknown>('TEST_ENTITY_FACADE');
      const providers: Array<Record<string, unknown>> = [{ provide: facadeToken, useValue: facadeOf(descriptor) }];
      if (stateControl) providers.push({ provide: ENTITY_STATE_CONTROL, useValue: stateControl });
      return setup(providers, { 'Test Entity': facadeToken });
    }

    function stateControlAnswering(answer: EntityStateControl['stateAttributeOf']): EntityStateControl {
      return { component: class {}, stateAttributeOf: answer };
    }

    it('turns the attribute the state control names into a STATE control', async () => {
      const descriptor = governedDescriptor();
      const resolver = setupWithStateControl(descriptor, stateControlAnswering(async () => 'status'));

      await resolver.resolve('Test Entity');

      expect(attrOf(descriptor, 'status')?.formControlType).toBe(FormControlType.STATE);
      expect(attrOf(descriptor, 'name')?.formControlType).toBe(FormControlType.TEXT_BOX);
    });

    it('turns a metadata-defined embedded child attribute into a STATE control', async () => {
      const childDefinition = {
        ...ORDER_LINE_DEFINITION,
        attributes: [...ORDER_LINE_DEFINITION.attributes!, { code: 'phase', name: 'Phase', displayOrder: 4, valueKind: 'ENUM' as const, formControlType: 'DROPDOWN', enumValues: ['OPEN', 'CLOSED'] }],
      };
      const resolver = setup([
        {
          provide: ENTITY_STATE_CONTROL,
          useValue: stateControlAnswering((descriptor) => (descriptor.entityName === 'Order Line' ? 'phase' : undefined)),
        },
      ]);

      await resolve(resolver, 'Order', [childDefinition, ORDER_DEFINITION]);

      const childDescriptor = TestBed.inject(DynamicEntityRegistry).descriptorOf('Order Line');
      expect(childDescriptor?.attrDescriptors.find((attribute) => attribute.attrName === 'phase')?.formControlType).toBe(FormControlType.STATE);
    });

    it('marks a metadata-defined embedded child attribute as read-only', async () => {
      const childDefinition = {
        ...ORDER_LINE_DEFINITION,
        attributes: [...(ORDER_LINE_DEFINITION.attributes ?? []), { code: 'finishTime', name: 'Finish time', displayOrder: 4, valueKind: 'DATE_TIME' as const, formControlType: 'DATE' }],
      };
      const resolver = setup([
        {
          provide: ENTITY_READ_ONLY_ATTRIBUTES,
          useValue: { readOnlyAttributesOf: (descriptor: BaseEntityDescriptor) => (descriptor.entityName === 'Order Line' ? ['finishTime'] : []) },
        },
      ]);

      await resolve(resolver, 'Order', [childDefinition, ORDER_DEFINITION]);

      const childDescriptor = TestBed.inject(DynamicEntityRegistry).descriptorOf('Order Line');
      const finishTime = childDescriptor?.attrDescriptors.find((attribute) => attribute.attrName === 'finishTime');
      expect(finishTime?.formControlType).toBe(FormControlType.DATE);
      expect(finishTime?.disabled).toBe(true);
    });

    it('finds the attribute inside a flexbox too, and accepts a synchronous answer', async () => {
      const descriptor = governedDescriptor();
      const resolver = setupWithStateControl(descriptor, stateControlAnswering(() => 'phase'));

      await resolver.resolve('Test Entity');

      expect(attrOf(descriptor, 'phase')?.formControlType).toBe(FormControlType.STATE);
      expect(attrOf(descriptor, 'status')?.formControlType).toBe(FormControlType.TEXT_BOX);
    });

    it('leaves the descriptor alone without a state control', async () => {
      const descriptor = governedDescriptor();

      await setupWithStateControl(descriptor).resolve('Test Entity');

      expect(attrOf(descriptor, 'status')?.formControlType).toBe(FormControlType.TEXT_BOX);
    });

    it('leaves the descriptor alone when no machine governs the entity', async () => {
      const descriptor = governedDescriptor();

      await setupWithStateControl(descriptor, stateControlAnswering(async () => undefined)).resolve('Test Entity');

      expect(attrOf(descriptor, 'status')?.formControlType).toBe(FormControlType.TEXT_BOX);
      expect(attrOf(descriptor, 'phase')?.formControlType).toBe(FormControlType.DROPDOWN);
    });

    it('leaves the descriptor alone when the named attribute does not exist', async () => {
      const descriptor = governedDescriptor();

      const screens = await setupWithStateControl(descriptor, stateControlAnswering(() => 'nonexistent')).resolve('Test Entity');

      expect(screens?.descriptor).toBe(descriptor);
      expect(attrOf(descriptor, 'status')?.formControlType).toBe(FormControlType.TEXT_BOX);
    });

    /** An optional feature that cannot answer must not cost the entity its screens. */
    it('still resolves, with the attribute editable, when the state control rejects', async () => {
      const descriptor = governedDescriptor();
      const resolver = setupWithStateControl(descriptor, stateControlAnswering(() => Promise.reject(new Error('base-state is unreachable'))));

      const screens = await resolver.resolve('Test Entity');

      expect(screens?.descriptor).toBe(descriptor);
      expect(attrOf(descriptor, 'status')?.formControlType).toBe(FormControlType.TEXT_BOX);
    });

    it('still resolves, with the attribute editable, when the state control throws synchronously', async () => {
      const descriptor = governedDescriptor();
      const resolver = setupWithStateControl(
        descriptor,
        stateControlAnswering(() => {
          throw new Error('base-state is misconfigured');
        }),
      );

      const screens = await resolver.resolve('Test Entity');

      expect(screens?.descriptor).toBe(descriptor);
      expect(attrOf(descriptor, 'status')?.formControlType).toBe(FormControlType.TEXT_BOX);
    });
  });

  describe('calculated attributes', () => {
    function descriptorOf(): BaseEntityDescriptor {
      const attrs = [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name'), new BaseEntityAttrDescriptor('total', FormControlType.TEXT_BOX, 'Total'), new BaseEntityAttrDescriptor('status', FormControlType.STATE, 'Status')];
      return new BaseEntityDescriptor({ entityName: 'Test Entity', entityTitle: 'Test Entity', attrDescriptors: attrs });
    }

    function resolverFor(descriptor: BaseEntityDescriptor, answer?: EntityCalculatedControl['calculatedAttributesOf']) {
      const facadeToken = new InjectionToken<unknown>('TEST_ENTITY_FACADE');
      const providers: Array<Record<string, unknown>> = [{ provide: facadeToken, useValue: facadeOf(descriptor) }];
      if (answer) providers.push({ provide: ENTITY_CALCULATED_CONTROL, useValue: { component: class {}, calculatedAttributesOf: answer } });
      return setup(providers, { 'Test Entity': facadeToken });
    }

    const typeOf = (descriptor: BaseEntityDescriptor, name: string) => (descriptor.attrDescriptors as BaseEntityAttrDescriptor[]).find((attr) => attr.attrName === name)?.formControlType;

    it('turns the attributes the calculated control names into CALCULATED controls, idempotently', async () => {
      const descriptor = descriptorOf();
      const resolver = resolverFor(descriptor, async () => ['total']);

      await resolver.resolve('Test Entity');
      await resolver.resolve('Test Entity');

      expect(typeOf(descriptor, 'total')).toBe(FormControlType.CALCULATED);
      expect(typeOf(descriptor, 'name')).toBe(FormControlType.TEXT_BOX);
    });

    it('leaves an attribute a state machine governs a STATE control', async () => {
      const descriptor = descriptorOf();

      await resolverFor(descriptor, () => ['status']).resolve('Test Entity');

      expect(typeOf(descriptor, 'status')).toBe(FormControlType.STATE);
    });

    it('leaves the descriptor alone without a calculated control', async () => {
      const descriptor = descriptorOf();

      await resolverFor(descriptor).resolve('Test Entity');

      expect(typeOf(descriptor, 'total')).toBe(FormControlType.TEXT_BOX);
    });

    it.each([
      ['rejects', () => Promise.reject(new Error('base-calculation is unreachable'))],
      ['throws synchronously', () => { throw new Error('misconfigured'); }],
    ])('still resolves, with the attribute editable, when the calculated control %s', async (_case, answer) => {
      const descriptor = descriptorOf();

      const screens = await resolverFor(descriptor, answer as EntityCalculatedControl['calculatedAttributesOf']).resolve('Test Entity');

      expect(screens?.descriptor).toBe(descriptor);
      expect(typeOf(descriptor, 'total')).toBe(FormControlType.TEXT_BOX);
    });
  });

  /**
   * The rows are part of the owner's payload and are still listed on its form; they just cannot be opened.
   * Refusing to mount the owner's screens over it would be the worse reading of an incomplete aggregate.
   */
  it('skips an embedded child nothing can resolve, keeping the owner mountable', async () => {
    const orphanOwner: EntityDefinition = {
      code: 'owner',
      name: 'Owner',
      attributes: [
        { code: 'name', formControlType: 'TEXT', isLinkToDetails: true },
        { code: 'rows', formControlType: 'EMBEDDED_COMPONENTS', linkedEntityType: 'deleted-child' },
      ],
    };

    const screens = await resolve(setup(), 'Owner', [orphanOwner]);

    expect(screens?.descriptor.entityName).toBe('Owner');
    expect(screens?.embeddedChildren).toEqual([]);
  });

  it('expands a self-nesting child one level per navigation, rather than eagerly or not at all', async () => {
    const selfNesting: EntityDefinition = {
      code: 'nav-item',
      name: 'Nav Item',
      isEmbedded: true,
      componentParents: ['nav-item'],
      attributes: [
        { code: 'label', formControlType: 'TEXT', isLinkToDetails: true },
        { code: 'children', formControlType: 'EMBEDDED_COMPONENTS', linkedEntityType: 'nav-item' },
      ],
    };

    const screens = await resolve(setup(), 'Nav Item', [selfNesting]);
    const child = screens?.embeddedChildren[0];

    expect(child?.entityName).toBe('Nav Item');
    // Each call of the thunk yields the next level, which is what makes the depth unbounded and finite.
    expect(child?.children?.().map((grandChild) => grandChild.entityName)).toEqual(['Nav Item']);
    expect(child?.children?.()[0].children?.().map((grandChild) => grandChild.entityName)).toEqual(['Nav Item']);
  });
});
