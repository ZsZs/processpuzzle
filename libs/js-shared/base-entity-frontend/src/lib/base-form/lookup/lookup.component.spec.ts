import { InjectionToken, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl } from '@angular/forms';
import { By } from '@angular/platform-browser';
import { describe, expect, it, vi } from 'vitest';
import { FormControlType } from '../../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../../base-entity/base-entity-attr.descriptor';
import { BaseFormNavigatorSingletonStore } from '../../base-form-navigator/base-form-navigator.store';
import { BASE_ENTITY_FACADE_REGISTRY } from '../../base-entity-facade/base-entity-facade-registry';
import { TestEntity } from '../../test-entity';
import { setupFormControlTest } from '../../../test-setup';
import { LookupTable } from './lookup-table';
import { LookupComponent } from './lookup.component';

describe('LookupComponent', () => {
  const lookupItems: LookupTable[] = [
    { id: '1', key: 'not-started', value: 'Not Started' },
    { id: '2', key: 'in-progress', value: 'In Progress', description: 'Work is active' },
    { id: '3', key: 'on-hold', value: 'On Hold' },
  ];

  function createLookupStore(items: LookupTable[] = lookupItems) {
    return {
      entities: signal(items),
      load: vi.fn(),
      loadById: vi.fn((id: string) => items.find((lookupItem) => lookupItem.id === id || lookupItem.key === id || lookupItem.code === id)),
    };
  }

  function createLookupConfig(): BaseEntityAttrDescriptor {
    const config = new BaseEntityAttrDescriptor('selectable', FormControlType.LOOKUP, 'Project Status');
    config.linkedEntityType = 'ProjectStatus';
    return config;
  }

  function provideLookupFacade(lookupStore: ReturnType<typeof createLookupStore>, entityType = 'ProjectStatus') {
    const facadeToken = new InjectionToken<{ store: ReturnType<typeof createLookupStore> }>('LOOKUP_FACADE');
    const facade = { store: lookupStore };
    return [
      { provide: facadeToken, useValue: facade },
      { provide: BASE_ENTITY_FACADE_REGISTRY, useValue: { [entityType]: facadeToken } },
    ];
  }

  it('loads the lookup table and displays the value for the current key.', async () => {
    const config = createLookupConfig();
    const entity = new TestEntity('source-id', 'Source entity');
    Reflect.set(entity, 'selectable', 'in-progress');
    const lookupStore = createLookupStore();

    const { fixture } = await setupFormControlTest(LookupComponent, config, entity, provideLookupFacade(lookupStore));

    expect(lookupStore.load).toHaveBeenCalledWith({ allPages: true });
    expect((fixture.debugElement.query(By.css('input[matInput]')).nativeElement as HTMLInputElement).value).toEqual('In Progress');
  });

  it('uses country codes as lookup keys and localized country names as labels.', async () => {
    const config = createLookupConfig();
    config.linkedEntityType = 'Country';
    const entity = new TestEntity('source-id', 'Source entity');
    Reflect.set(entity, 'selectable', 'DE');
    const countryStore = createLookupStore([{ id: 'country-de', code: 'DE' }, { id: 'country-us', code: 'US' }]);

    const { fixture, component } = await setupFormControlTest(LookupComponent, config, entity, provideLookupFacade(countryStore, 'Country'));
    const lookupComponent = component as LookupComponent<TestEntity>;

    expect((fixture.debugElement.query(By.css('input[matInput]')).nativeElement as HTMLInputElement).value).toEqual('Germany');
    lookupComponent.displayControl.setValue('united');
    expect(lookupComponent.filteredLookupItems().map((item) => item.code)).toEqual(['US']);
    lookupComponent.selectLookupItem('US');

    expect(lookupComponent.formGroup.get(config.attrName)?.value).toEqual('US');
    expect(lookupComponent.displayControl.value).toEqual('United States');
  });

  it('filters lookup items by typed text.', async () => {
    const config = createLookupConfig();
    const entity = new TestEntity('source-id', 'Source entity');
    const lookupStore = createLookupStore();

    const { component } = await setupFormControlTest(LookupComponent, config, entity, provideLookupFacade(lookupStore));
    const lookupComponent = component as LookupComponent<TestEntity>;

    lookupComponent.displayControl.setValue('hold');

    expect(lookupComponent.filteredLookupItems()).toEqual([{ id: '3', key: 'on-hold', value: 'On Hold' }]);
  });

  it('saves the selected lookup key to the form control and entity.', async () => {
    const config = createLookupConfig();
    const entity = new TestEntity('source-id', 'Source entity');
    const lookupStore = createLookupStore();

    const { component } = await setupFormControlTest(LookupComponent, config, entity, provideLookupFacade(lookupStore));
    const lookupComponent = component as LookupComponent<TestEntity>;

    lookupComponent.selectLookupItem('on-hold');

    expect(lookupComponent.formGroup.get(config.attrName)?.value).toEqual('on-hold');
    expect(Reflect.get(entity, config.attrName)).toEqual('on-hold');
    expect(lookupComponent.displayControl.value).toEqual('On Hold');
  });

  it('replaces an existing lookup key and marks the form dirty.', async () => {
    const config = createLookupConfig();
    const entity = new TestEntity('source-id', 'Source entity');
    Reflect.set(entity, 'selectable', 'in-progress');
    const lookupStore = createLookupStore();

    const { component } = await setupFormControlTest(LookupComponent, config, entity, provideLookupFacade(lookupStore));
    const lookupComponent = component as LookupComponent<TestEntity>;

    lookupComponent.displayControl.setValue('hold');
    lookupComponent.selectLookupItem('on-hold');

    expect(lookupComponent.formGroup.get(config.attrName)?.value).toEqual('on-hold');
    expect(Reflect.get(entity, config.attrName)).toEqual('on-hold');
    expect(lookupComponent.displayControl.value).toEqual('On Hold');
    expect(lookupComponent.formGroup.dirty).toBe(true);
    expect(lookupComponent.formGroup.get(config.attrName)?.dirty).toBe(true);
  });

  it('navigates to the referenced lookup entity without selection mode.', async () => {
    const config = createLookupConfig();
    const entity = new TestEntity('source-id', 'Source entity');
    Reflect.set(entity, 'selectable', 'in-progress');
    const lookupStore = createLookupStore();

    const { component } = await setupFormControlTest(LookupComponent, config, entity, provideLookupFacade(lookupStore));
    const formNavigator = TestBed.inject(BaseFormNavigatorSingletonStore);
    vi.spyOn(formNavigator, 'determineCurrentUrl').mockReturnValue('/test-entity/source-id/details');
    vi.spyOn(formNavigator, 'navigateToRelated').mockResolvedValue(undefined);

    const lookupComponent = component as LookupComponent<TestEntity>;
    lookupComponent.navigateToRelated();

    expect(formNavigator.navigateToRelated).toHaveBeenCalledWith('ProjectStatus', '2', '/test-entity/source-id/details');
  });

  describe('the day of a lookup with validity', () => {
    async function setupWithDateAttribute(initialDay: string) {
      const config = createLookupConfig();
      config.asOfAttribute = 'invoiceDate';
      const lookupStore = createLookupStore();
      const { component } = await setupFormControlTest(LookupComponent, config, new TestEntity('source-id', 'Source entity'), provideLookupFacade(lookupStore));
      const lookup = component as LookupComponent<TestEntity>;
      const day = new FormControl(initialDay, { nonNullable: true });
      lookup.formGroup.addControl('invoiceDate', day);
      lookupStore.load.mockClear();
      lookup.ngOnInit();
      return { lookupStore, day };
    }

    it('loads the records valid on the day the named attribute holds.', async () => {
      const { lookupStore } = await setupWithDateAttribute('2025-06-01');

      expect(lookupStore.load).toHaveBeenCalledWith({ allPages: true, asOf: '2025-06-01' });
    });

    it('loads them again when that day changes.', async () => {
      const { lookupStore, day } = await setupWithDateAttribute('2025-06-01');

      day.setValue('2024-01-01');

      expect(lookupStore.load).toHaveBeenLastCalledWith({ allPages: true, asOf: '2024-01-01' });
    });

    it('loads every record, server-side defaults apply, while the day is not yet a date.', async () => {
      const { lookupStore, day } = await setupWithDateAttribute('');

      expect(lookupStore.load).toHaveBeenCalledWith({ allPages: true });

      day.setValue('not a date');
      expect(lookupStore.load).toHaveBeenLastCalledWith({ allPages: true });
    });
  });
});
