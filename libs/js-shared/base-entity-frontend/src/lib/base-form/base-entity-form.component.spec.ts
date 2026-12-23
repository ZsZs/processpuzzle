import { signal } from '@angular/core';
import { By } from '@angular/platform-browser';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { TestEntity } from '../test-entity';
import { FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { PREVIOUS_PAYLOAD_KEY, RULE_ENGINE, RuleEngine, RuleEvaluationResult } from '../rule-engine/rule-engine';
import { RuleViolationsSingletonStore } from '../rule-engine/rule-violations.store';
import { setupFormComponentTest } from '../../test-setup';
import { describe, expect, it, vi } from 'vitest';
import { MatDialog } from '@angular/material/dialog';
import { UnsavedChangesRegistry } from './unsaved-changes/unsaved-changes.registry';
import { ENTITY_STATE_CONTROL, type PendingEntityStateTransition } from './state/entity-state-control';
import { LabelComponent } from './label/label.component';
import { EmbeddedAggregateAccessor } from '../base-entity-embedded/embedded-aggregate.accessor';

describe('GenericEntityFormComponent', () => {
  const labelConfig = new BaseEntityAttrDescriptor('description', FormControlType.LABEL);
  const checkboxConfig: BaseEntityAttrDescriptor = new BaseEntityAttrDescriptor('boolean', FormControlType.CHECKBOX, 'Is project approved from the business?', undefined, false);
  const testEntity: TestEntity = new TestEntity('1', 'test-entity', 'description of the entity', true);

  describe('sanity tests', () => {
    it('should create', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      expect(component).toBeTruthy();
    });
  });

  describe('template structure contains:', () => {
    it('mat-card, mat-card-content, mat-card-actions', async () => {
      const { fixture } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      const matCard = fixture.debugElement.query(By.css('mat-card')).nativeElement;
      expect(matCard).toBeTruthy();

      const matCardContent = fixture.debugElement.query(By.css('mat-card-content')).nativeElement;
      expect(matCardContent).toBeTruthy();

      const matCardActions = fixture.debugElement.query(By.css('mat-card-actions')).nativeElement;
      expect(matCardActions).toBeTruthy();
    });

    it('form and the form controls', async () => {
      const { fixture } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      const form = fixture.debugElement.query(By.css('form')).nativeElement;
      expect(form).toBeTruthy();

      const checkbox = fixture.debugElement.query(By.css('form > base-checkbox')).nativeElement;
      expect(checkbox).toBeTruthy();

      const label = fixture.debugElement.query(By.css('form > base-label')).nativeElement;
      expect(label).toBeTruthy();
    });
  });

  describe('a retired record of a shared type:', () => {
    const retired = Object.assign(new TestEntity('1', 'test-entity', 'description of the entity', true), { retiredAt: '2026-11-16T10:00:00Z' });

    /** The facade sets `reinstate` before anything renders; the harness renders first, so the descriptor is swapped for a copy that has it. */
    function reinstatableWith(component: { entityDescriptor: unknown }, reinstate: () => unknown) {
      const current = (component.entityDescriptor as () => object)();
      const copy = Object.assign(Object.create(Object.getPrototypeOf(current)), current, { reinstate });
      (component.entityDescriptor as unknown as { set(value: object): void }).set(copy);
    }

    it('shows the retired notice, and offers Reinstate only where the entity can be reinstated', async () => {
      const reinstate = vi.fn().mockReturnValue(of({}));
      const { fixture, component } = await setupFormComponentTest([labelConfig, checkboxConfig], retired);
      reinstatableWith(component, reinstate);
      fixture.detectChanges();
      await fixture.whenStable();

      expect(fixture.debugElement.query(By.css('[data-testid=retired-notice]'))).toBeTruthy();
      expect(fixture.debugElement.query(By.css('button#reinstate'))).toBeTruthy();
    });

    it('offers no Reinstate without a way to reinstate, and no notice for a live record', async () => {
      const retiredOnly = await setupFormComponentTest([labelConfig, checkboxConfig], retired);
      expect(retiredOnly.fixture.debugElement.query(By.css('[data-testid=retired-notice]'))).toBeTruthy();
      expect(retiredOnly.fixture.debugElement.query(By.css('button#reinstate'))).toBeNull();

      TestBed.resetTestingModule();
      const live = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      reinstatableWith(live.component, vi.fn());
      live.fixture.detectChanges();
      expect(live.fixture.debugElement.query(By.css('[data-testid=retired-notice]'))).toBeNull();
      expect(live.component.canReinstate()).toBe(false);
    });

    it('offers Reinstate for an owner-written record only to an organization that can write it', async () => {
      const ownerRecord = Object.assign(new TestEntity('1', 'test-entity', 'description of the entity', true), {
        retiredAt: '2026-11-16T10:00:00Z',
        canWrite: true,
      });
      const owner = await setupFormComponentTest([labelConfig, checkboxConfig], ownerRecord, false, [], {
        isEditable: (entity) => {
          const row = entity as TestEntity & { canWrite?: boolean; retiredAt?: string };
          return !row.retiredAt && row.canWrite === true;
        },
      });
      reinstatableWith(owner.component, vi.fn());

      expect(owner.component.canReinstate()).toBe(true);

      TestBed.resetTestingModule();
      const otherRecord = Object.assign(new TestEntity('1', 'test-entity', 'description of the entity', true), {
        retiredAt: '2026-11-16T10:00:00Z',
        canWrite: false,
      });
      const other = await setupFormComponentTest([labelConfig, checkboxConfig], otherRecord, false, [], {
        isEditable: (entity) => {
          const row = entity as TestEntity & { canWrite?: boolean; retiredAt?: string };
          return !row.retiredAt && row.canWrite === true;
        },
      });
      reinstatableWith(other.component, vi.fn());

      expect(other.component.canReinstate()).toBe(false);
    });

    /** The route can render before the store has the row; that must not throw. */
    it('is not retired while the row is not loaded', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      component.entity = (() => undefined) as unknown as typeof component.entity;

      expect(component.isRetired()).toBe(false);
    });

    it('onReinstate() reinstates the record and re-reads it', async () => {
      const reinstate = vi.fn().mockReturnValue(of({}));
      const { component, store } = await setupFormComponentTest([labelConfig, checkboxConfig], retired);
      reinstatableWith(component, reinstate);
      vi.spyOn(store, 'reload').mockResolvedValue(testEntity);

      await component.onReinstate();

      expect(reinstate).toHaveBeenCalledWith(component.entityId());
      expect(store.reload).toHaveBeenCalledWith(component.entityId());
    });

    it('onReinstate() does nothing for a record that is not retired', async () => {
      const reinstate = vi.fn().mockReturnValue(of({}));
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      reinstatableWith(component, reinstate);

      await component.onReinstate();

      expect(reinstate).not.toHaveBeenCalled();
    });
  });

  describe('form actions:', () => {
    it('onCancel()', async () => {
      // SETUP:
      const { fixture, component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      vi.spyOn(component, 'onCancel');
      const cancelButton = fixture.debugElement.query(By.css('mat-card-actions > button#cancel')).nativeElement;

      // EXERCISE:
      cancelButton.click();

      // VERIFY:
      expect(cancelButton).toBeTruthy();
      expect(component.onCancel).toHaveBeenCalled();
    });

    /** An embedded child's Save only staged this document; abandoning the form must not leave that behind. */
    it('onCancel() discards the embedded-child changes staged in the document', async () => {
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      fixture.detectChanges();
      await fixture.whenStable();
      vi.spyOn(store, 'hasStagedChanges').mockReturnValue(true);
      vi.spyOn(store, 'reload').mockResolvedValue(testEntity);
      vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);

      await component.onCancel();

      expect(store.reload).toHaveBeenCalledWith(component.entityId());
      expect(formNavigator.navigateBack).toHaveBeenCalled();
    });

    it('onCancel() re-reads nothing when no child change is staged', async () => {
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      fixture.detectChanges();
      await fixture.whenStable();
      vi.spyOn(store, 'reload');
      vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);

      await component.onCancel();

      expect(store.reload).not.toHaveBeenCalled();
    });

    it('onSubmit(), when its an existing object updates it in store.', async () => {
      // SETUP:
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      fixture.detectChanges();
      await fixture.whenStable();
      const checkbox = fixture.debugElement.query(By.css('form input[type=checkbox]')).nativeElement;
      checkbox.click(); // trigger form changes (dirty)
      checkbox.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      vi.spyOn(component, 'onSubmit');
      vi.spyOn(store, 'update');
      vi.spyOn(store, 'setCurrentEntity');
      vi.spyOn(formNavigator, 'navigateBack');

      // EXERCISE:
      fixture.debugElement.query(By.css('form')).nativeElement.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
      await new Promise((resolve) => setTimeout(resolve, 0));
      await fixture.whenStable();

      // VERIFY:
      expect(component.onSubmit).toHaveBeenCalled();
      expect(store.update).toHaveBeenCalledWith({ ...testEntity, ...component.baseEntityForm.value });
      expect(store.setCurrentEntity).toHaveBeenCalledWith(undefined);
      expect(formNavigator.navigateBack).toHaveBeenCalled();
    });

    it('onSubmit() stays on the form, dirty, when the store refuses the save', async () => {
      // SETUP:
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      fixture.detectChanges();
      await fixture.whenStable();
      component.baseEntityForm.markAsDirty();
      vi.spyOn(store, 'update').mockResolvedValue(undefined);
      vi.spyOn(store, 'setCurrentEntity');
      vi.spyOn(formNavigator, 'navigateBack');

      // EXERCISE:
      await component.onSubmit();

      // VERIFY:
      expect(store.update).toHaveBeenCalled();
      expect(formNavigator.navigateBack).not.toHaveBeenCalled();
      expect(component.baseEntityForm.dirty).toBe(true);
      expect(store.setCurrentEntity).toHaveBeenLastCalledWith(component.entityId());
    });

    it('enables Save and fires a state-only transition without an ordinary entity update', async () => {
      const state = new BaseEntityAttrDescriptor('state', FormControlType.STATE, 'State');
      const entity = Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', true), { state: 'DRAFT', version: 7 });
      const transition: PendingEntityStateTransition = { kind: 'STATE_TRANSITION', triggerKey: 'withdraw', targetStateKey: 'CANCELED' };
      const stateControl = {
        component: LabelComponent,
        stateAttributeOf: vi.fn(() => 'state'),
        fireTransition: vi.fn(async () => true),
      };
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([state], entity, false, [{ provide: ENTITY_STATE_CONTROL, useValue: stateControl }]);
      fixture.detectChanges();
      await fixture.whenStable();
      const stateFormControl = component.baseEntityForm.get('state');
      stateFormControl?.setValue(transition);
      stateFormControl?.markAsDirty();
      vi.spyOn(store, 'update');
      vi.spyOn(store, 'reload').mockResolvedValue(Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', true), { state: 'CANCELED', version: 8 }));
      vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);

      expect(component.saveDisabled()).toBe(false);
      fixture.detectChanges();
      fixture.debugElement.query(By.css('form')).nativeElement.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
      await new Promise((resolve) => setTimeout(resolve, 0));
      await fixture.whenStable();

      expect(store.update).not.toHaveBeenCalled();
      expect(stateControl.fireTransition).toHaveBeenCalledTimes(1);
      expect(stateControl.fireTransition).toHaveBeenCalledWith(component.entityDescriptor().entityName, entity.id, transition, 7);
      expect(store.reload).toHaveBeenCalledWith(entity.id);
      expect(formNavigator.navigateBack).toHaveBeenCalled();
    });

    it('enables the Save button when a state transition is staged, and clicking it fires the transition', async () => {
      const state = new BaseEntityAttrDescriptor('state', FormControlType.STATE, 'State');
      const entity = Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', true), { state: 'DRAFT', version: 7 });
      const transition: PendingEntityStateTransition = { kind: 'STATE_TRANSITION', triggerKey: 'withdraw', targetStateKey: 'CANCELED' };
      const stateControl = {
        component: LabelComponent,
        stateAttributeOf: vi.fn(() => 'state'),
        fireTransition: vi.fn(async () => true),
      };
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([state], entity, false, [{ provide: ENTITY_STATE_CONTROL, useValue: stateControl }]);
      fixture.detectChanges();
      await fixture.whenStable();
      const saveButton = (): HTMLButtonElement => fixture.debugElement.query(By.css('button#submit')).nativeElement;
      expect(saveButton().disabled).toBe(true);

      // The way the state control stages a transition.
      const stateFormControl = component.baseEntityForm.get('state');
      stateFormControl?.setValue(transition);
      stateFormControl?.markAsDirty();
      component.baseEntityForm.markAsDirty();
      fixture.detectChanges();
      await fixture.whenStable();
      expect(saveButton().disabled).toBe(false);

      vi.spyOn(store, 'update');
      vi.spyOn(store, 'reload').mockResolvedValue(Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', true), { state: 'CANCELED', version: 8 }));
      vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);

      saveButton().click();
      await new Promise((resolve) => setTimeout(resolve, 0));
      await fixture.whenStable();

      expect(stateControl.fireTransition).toHaveBeenCalledTimes(1);
      expect(store.update).not.toHaveBeenCalled();
    });

    it('reloads and clears a staged transition when the machine refuses it', async () => {
      const state = new BaseEntityAttrDescriptor('state', FormControlType.STATE, 'State');
      const entity = Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', true), { state: 'DRAFT', version: 7 });
      const transition: PendingEntityStateTransition = { kind: 'STATE_TRANSITION', triggerKey: 'withdraw', targetStateKey: 'CANCELED' };
      const stateControl = {
        component: LabelComponent,
        stateAttributeOf: vi.fn(() => 'state'),
        fireTransition: vi.fn(async () => false),
      };
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([state], entity, false, [{ provide: ENTITY_STATE_CONTROL, useValue: stateControl }]);
      fixture.detectChanges();
      await fixture.whenStable();
      component.baseEntityForm.get('state')?.setValue(transition);
      component.baseEntityForm.get('state')?.markAsDirty();
      vi.spyOn(store, 'reload').mockResolvedValue(Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', true), { state: 'DRAFT', version: 7 }));
      vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);

      await component.onSubmit();

      expect(store.reload).toHaveBeenCalledWith(entity.id);
      expect(component.baseEntityForm.get('state')?.value).toBe('DRAFT');
      expect(formNavigator.navigateBack).not.toHaveBeenCalled();
    });

    it('saves ordinary fields before firing the staged transition with the updated version', async () => {
      const state = new BaseEntityAttrDescriptor('state', FormControlType.STATE, 'State');
      const entity = Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', true), { state: 'DRAFT', version: 7 });
      const transition: PendingEntityStateTransition = { kind: 'STATE_TRANSITION', triggerKey: 'withdraw', targetStateKey: 'CANCELED' };
      const stateControl = {
        component: LabelComponent,
        stateAttributeOf: vi.fn(() => 'state'),
        fireTransition: vi.fn(async () => true),
      };
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([state, checkboxConfig], entity, false, [{ provide: ENTITY_STATE_CONTROL, useValue: stateControl }]);
      fixture.detectChanges();
      await fixture.whenStable();
      component.baseEntityForm.get('state')?.setValue(transition);
      component.baseEntityForm.get('state')?.markAsDirty();
      const booleanControl = component.baseEntityForm.get('boolean');
      booleanControl?.setValue(false);
      booleanControl?.markAsDirty();
      const updated = Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', false), { state: 'DRAFT', version: 8 });
      vi.spyOn(store, 'update').mockResolvedValue(updated);
      vi.spyOn(store, 'reload').mockResolvedValue(Object.assign(new TestEntity('race-1', 'TestEntity', 'A race', false), { state: 'CANCELED', version: 9 }));
      vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);

      await component.onSubmit();

      expect(store.update).toHaveBeenCalledWith({ ...entity, ...component.baseEntityForm.value });
      expect((store.update as ReturnType<typeof vi.fn>).mock.invocationCallOrder[0]).toBeLessThan(stateControl.fireTransition.mock.invocationCallOrder[0]);
      expect(stateControl.fireTransition).toHaveBeenCalledWith(component.entityDescriptor().entityName, entity.id, transition, 8);
      expect(store.reload).toHaveBeenCalledWith(entity.id);
    });

    it('onSubmit(), when its new object saves it in store.', async () => {
      // SETUP:
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], undefined, true);
      TestBed.flushEffects();
      fixture.detectChanges();
      await fixture.whenStable();
      const checkbox = fixture.debugElement.query(By.css('form input[type=checkbox]')).nativeElement;
      checkbox.click(); // trigger form changes (dirty)
      component.baseEntityForm.get('description')?.setValue('hello world');
      checkbox.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      vi.spyOn(component, 'onSubmit');
      vi.spyOn(store, 'add');
      vi.spyOn(store, 'setCurrentEntity');
      vi.spyOn(formNavigator, 'navigateBack');

      // EXERCISE:
      fixture.debugElement.query(By.css('form')).nativeElement.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
      await new Promise((resolve) => setTimeout(resolve, 0));
      await fixture.whenStable();

      // VERIFY:
      expect(component.onSubmit).toHaveBeenCalled();
      expect(store.add).toHaveBeenCalledWith({ ...component.entity(), ...component.baseEntityForm.value });
      expect(store.setCurrentEntity).toHaveBeenCalledWith(undefined);
      expect(formNavigator.navigateBack).toHaveBeenCalled();
    });

    it('ignores another submit while a save is in flight', async () => {
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], undefined, true);
      fixture.detectChanges();
      await fixture.whenStable();
      component.baseEntityForm.get('description')?.setValue('hello world');
      component.baseEntityForm.markAsDirty();
      vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);

      let finishSave!: () => void;
      const pendingSave = new Promise<void>((resolve) => {
        finishSave = resolve;
      });
      const add = vi.spyOn(store, 'add').mockImplementation(async (entity) => {
        await pendingSave;
        return entity;
      });

      const firstSubmit = component.onSubmit();
      const secondSubmit = component.onSubmit();

      expect(add).toHaveBeenCalledTimes(1);
      expect(component.saveDisabled()).toBe(true);

      finishSave();
      await Promise.all([firstSubmit, secondSubmit]);
    });

    it('onSubmit() re-claims the navigator entity name an embedded child left behind, and leaves the form pristine', async () => {
      const { fixture, component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      fixture.detectChanges();
      await fixture.whenStable();
      component.baseEntityForm.get('boolean')?.setValue(false);
      component.baseEntityForm.markAsDirty();
      vi.spyOn(store, 'update').mockImplementation(async (entity) => entity);
      let entityNameOnNavigate: string | undefined;
      vi.spyOn(formNavigator, 'navigateBack').mockImplementation(async () => {
        entityNameOnNavigate = formNavigator.entityName();
      });
      formNavigator.setEntityName('embedded-child');

      await component.onSubmit();

      expect(entityNameOnNavigate).toBe(component.entityDescriptor().entityName);
      expect(component.baseEntityForm.pristine).toBe(true);
      expect(component.saveDisabled()).toBe(true);
    });

    it('enables Save after a signal-less programmatic mutation (zoneless-safe reactive binding)', async () => {
      // Reproduces the components-list navigator flow: setValue()/markAsDirty() with no DOM event and no signal write.
      const { fixture, component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      fixture.detectChanges();
      await fixture.whenStable();
      const submitButton = fixture.debugElement.query(By.css('button#submit')).nativeElement;
      expect(submitButton.disabled).toBe(true);

      const control = component.baseEntityForm.get('boolean');
      control?.setValue(false);
      control?.markAsDirty();
      fixture.detectChanges();

      expect(component.saveDisabled()).toBe(false);
      expect(submitButton.disabled).toBe(false);
    });

    it('enables Save when an embedded child has staged changes but the parent form is pristine', async () => {
      const { fixture, component, store } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      const stagedChanges = signal(false);
      vi.spyOn(store, 'hasStagedChanges').mockImplementation(() => stagedChanges());
      component.baseEntityForm.markAsDirty();
      component.baseEntityForm.markAsPristine();
      fixture.detectChanges();
      await fixture.whenStable();

      const submitButton = fixture.debugElement.query(By.css('button#submit')).nativeElement;
      expect(component.baseEntityForm.pristine).toBe(true);
      expect(component.hasUnsavedChanges()).toBe(false);
      expect(submitButton.disabled).toBe(true);

      stagedChanges.set(true);
      fixture.detectChanges();

      expect(component.hasUnsavedChanges()).toBe(true);
      expect(submitButton.disabled).toBe(false);
    });

    it('assigns the next sequence index to a new embedded row and enables Save', async () => {
      const indexAttribute = new BaseEntityAttrDescriptor('index', FormControlType.TEXT_BOX, 'Index');
      indexAttribute.required = true;
      const embeddedAggregateAccessor = {
        resolve: vi.fn().mockReturnValue({
          context: { path: [], attrName: 'laps' },
          rootPayload: { laps: [{ index: 1 }, { index: 3 }, { index: undefined }, { index: 'invalid' }] },
        }),
      };
      const { component } = await setupFormComponentTest([indexAttribute], new TestEntity(), true, [
        { provide: EmbeddedAggregateAccessor, useValue: embeddedAggregateAccessor },
      ], { entityName: 'Lap', componentParent: 'Race', isEmbedded: true });

      expect(component.baseEntityForm.get('index')?.value).toBe(4);
      expect(component.baseEntityForm.get('index')?.dirty).toBe(true);
      expect(component.saveDisabled()).toBe(false);
      expect(embeddedAggregateAccessor.resolve).toHaveBeenCalledWith('Lap');
    });

    it('treats an embedded row as writable when its containing document is', async () => {
      const embeddedAggregateAccessor = { resolve: vi.fn().mockReturnValue({ context: { path: [], attrName: 'laps' }, rootPayload: { canWrite: true } }) };
      const { component } = await setupFormComponentTest([], new TestEntity(), false, [{ provide: EmbeddedAggregateAccessor, useValue: embeddedAggregateAccessor }], {
        entityName: 'Lap',
        componentParent: 'Race',
        isEmbedded: true,
        isEditable: (entity) => (entity as { canWrite?: boolean }).canWrite === true,
      });

      expect(component.rowEditable()).toBe(true);
      expect(component.isReadOnly()).toBe(false);
    });

    it('keeps an embedded row read-only when its containing document is not writable', async () => {
      const embeddedAggregateAccessor = { resolve: vi.fn().mockReturnValue({ context: { path: [], attrName: 'laps' }, rootPayload: { canWrite: false } }) };
      const { component } = await setupFormComponentTest([], new TestEntity(), false, [{ provide: EmbeddedAggregateAccessor, useValue: embeddedAggregateAccessor }], {
        entityName: 'Lap',
        componentParent: 'Race',
        isEmbedded: true,
        isEditable: (entity) => (entity as { canWrite?: boolean }).canWrite === true,
      });

      expect(component.rowEditable()).toBe(false);
      expect(component.isReadOnly()).toBe(true);
    });

    it('onDelete() deletes the current entity and navigates back', async () => {
      const { component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      const deleteSpy = vi.spyOn(store, 'delete').mockResolvedValue(undefined);
      const navSpy = vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);

      await component.onDelete();

      expect(deleteSpy).toHaveBeenCalledWith(testEntity.id);
      expect(navSpy).toHaveBeenCalled();
    });
  });

  describe('unsaved changes:', () => {
    it('lets the user leave a form with nothing to lose, without asking', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      const open = vi.spyOn(TestBed.inject(MatDialog), 'open');

      expect(await component.confirmLeave()).toBe(true);
      expect(open).not.toHaveBeenCalled();
    });

    it('counts a changed form, and a document with changes staged by an embedded child, as unsaved', async () => {
      const { fixture, component, store } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      fixture.detectChanges();
      await fixture.whenStable();
      expect(component.hasUnsavedChanges()).toBe(false);

      vi.spyOn(store, 'hasStagedChanges').mockReturnValue(true);
      component.baseEntityForm.markAsDirty();
      component.baseEntityForm.markAsPristine();
      expect(component.hasUnsavedChanges()).toBe(true);
      expect(TestBed.inject(UnsavedChangesRegistry).hasUnsavedChanges()).toBe(true);
    });

    it('asks before leaving with unsaved changes, and stays when the user declines', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      component.baseEntityForm.markAsDirty();
      const open = vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({ afterClosed: () => of(false) } as never);

      expect(await component.confirmLeave()).toBe(false);
      expect(open).toHaveBeenCalled();
    });

    it('leaves when the user confirms', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      component.baseEntityForm.markAsDirty();
      vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({ afterClosed: () => of(true) } as never);

      expect(await component.confirmLeave()).toBe(true);
    });

    it('keeps its values under its own entity, and does not ask, while a round trip is under way', async () => {
      const { component, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      component.baseEntityForm.markAsDirty();
      formNavigator.beginRoundTrip();
      const open = vi.spyOn(TestBed.inject(MatDialog), 'open');

      expect(await component.confirmLeave()).toBe(true);
      expect(open).not.toHaveBeenCalled();
      expect(formNavigator.popFormSnapshot(component.entityDescriptor().entityName)).toEqual(component.baseEntityForm.getRawValue());
    });

    it('keeps the values of a form with only staged edits during a round trip, without asking', async () => {
      const { component, formNavigator, store } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      const stagedChanges = signal(false);
      vi.spyOn(store, 'hasStagedChanges').mockImplementation(() => stagedChanges());
      component.baseEntityForm.markAsDirty();
      component.baseEntityForm.markAsPristine();
      stagedChanges.set(true);
      formNavigator.beginRoundTrip();
      const open = vi.spyOn(TestBed.inject(MatDialog), 'open');

      expect(component.baseEntityForm.pristine).toBe(true);
      expect(component.hasUnsavedChanges()).toBe(true);
      expect(await component.confirmLeave()).toBe(true);
      expect(open).not.toHaveBeenCalled();
      expect(formNavigator.popFormSnapshot(component.entityDescriptor().entityName)).toBeDefined();
    });

    it('does not discard staged changes when a form is destroyed during a round trip', async () => {
      const { fixture, component, formNavigator, store } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      vi.spyOn(store, 'hasStagedChanges').mockReturnValue(true);
      const reload = vi.spyOn(store, 'reload').mockResolvedValue(testEntity);
      formNavigator.beginRoundTrip();

      expect(await component.confirmLeave()).toBe(true);
      fixture.destroy();

      expect(reload).not.toHaveBeenCalled();
    });

    it('does not ask after Cancel, which discards on purpose', async () => {
      const { component, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity);
      vi.spyOn(formNavigator, 'navigateBack').mockResolvedValue(undefined);
      component.baseEntityForm.markAsDirty();
      const open = vi.spyOn(TestBed.inject(MatDialog), 'open');

      await component.onCancel();

      expect(await component.confirmLeave()).toBe(true);
      expect(open).not.toHaveBeenCalled();
    });
  });

  describe('rule engine integration', () => {
    function makeRuleEngine(rules: Parameters<RuleEngine['evaluate']>[1][], evaluator?: (entity: unknown, rule: Parameters<RuleEngine['evaluate']>[1]) => RuleEvaluationResult): RuleEngine {
      return {
        loadRulesFor: vi.fn().mockReturnValue(of(rules)),
        evaluate: vi.fn().mockImplementation((entity, rule) => evaluator?.(entity, rule) ?? { ruleId: rule.id, passed: true, severity: rule.severity }),
      };
    }

    it('loadRules() subscribes on init and records the fetched rules', async () => {
      const ruleEngine = makeRuleEngine([{ id: 'r1', expression: 'true', severity: 'ERROR', fields: ['description'] }]);
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [{ provide: RULE_ENGINE, useValue: ruleEngine }]);

      expect(ruleEngine.loadRulesFor).toHaveBeenCalledWith('TestEntity');
      expect(component['rules']).toHaveLength(1);
    });

    it('loadRules() logs a warning when the rule engine fails', async () => {
      const ruleEngine: RuleEngine = {
        loadRulesFor: vi.fn().mockReturnValue(throwError(() => new Error('boom'))),
        evaluate: vi.fn(),
      };
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [{ provide: RULE_ENGINE, useValue: ruleEngine }]);
      const warnSpy = vi.spyOn(component['logger'], 'warn').mockImplementation(() => undefined);

      // trigger re-load by calling private loadRules manually
      component['loadRules']();

      expect(warnSpy).toHaveBeenCalled();
    });

    it('onFieldBlur() evaluates rules and stores failing violations on matching form controls', async () => {
      const violation: RuleEvaluationResult = { ruleId: 'r1', passed: false, severity: 'ERROR', message: 'Description required', fields: ['description'] };
      const ruleEngine = makeRuleEngine([{ id: 'r1', expression: 'x', severity: 'ERROR', fields: ['description'] }], () => violation);
      const { component, fixture } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [{ provide: RULE_ENGINE, useValue: ruleEngine }]);
      fixture.detectChanges();

      component.onFieldBlur();

      expect(component.violations()).toEqual([violation]);
      expect(component.hasErrorViolations()).toBe(true);
      const control = component.baseEntityForm.get('description');
      expect(control?.errors?.['ruleViolation']).toEqual({ message: 'Description required', severity: 'ERROR' });
      expect(control?.touched).toBe(true);
    });

    it('evaluates existing entities with their saved payload without adding it to the submitted payload', async () => {
      const evaluate = vi.fn<RuleEngine['evaluate']>().mockImplementation((_entity, rule) => ({ ruleId: rule.id, passed: true, severity: rule.severity }));
      const ruleEngine: RuleEngine = { loadRulesFor: vi.fn().mockReturnValue(of([{ id: 'r1', expression: 'true', severity: 'ERROR' }])), evaluate };
      const { component, store } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [{ provide: RULE_ENGINE, useValue: ruleEngine }]);
      const updateSpy = vi.spyOn(store, 'update');
      component.baseEntityForm.markAsDirty();

      component.onFieldBlur();
      await component.onSubmit();

      const evaluatedEntity = evaluate.mock.calls[0][0] as Record<string, unknown>;
      expect(evaluatedEntity[PREVIOUS_PAYLOAD_KEY]).toEqual(testEntity);
      expect(updateSpy).toHaveBeenCalledWith({ ...testEntity, ...component.baseEntityForm.value });
    });

    it('does not attach a previous payload when evaluating a new entity', async () => {
      const evaluate = vi.fn<RuleEngine['evaluate']>().mockImplementation((_entity, rule) => ({ ruleId: rule.id, passed: true, severity: rule.severity }));
      const ruleEngine: RuleEngine = { loadRulesFor: vi.fn().mockReturnValue(of([{ id: 'r1', expression: 'true', severity: 'ERROR' }])), evaluate };
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], undefined, true, [{ provide: RULE_ENGINE, useValue: ruleEngine }]);

      component.onFieldBlur();

      const evaluatedEntity = evaluate.mock.calls[0][0] as Record<string, unknown>;
      expect(evaluatedEntity).not.toHaveProperty(PREVIOUS_PAYLOAD_KEY);
    });

    it('re-evaluating rules clears previously applied violations from unrelated controls', async () => {
      const failing: RuleEvaluationResult = { ruleId: 'r1', passed: false, severity: 'ERROR', message: 'msg', fields: ['description'] };
      const evaluate = vi.fn<RuleEngine['evaluate']>().mockReturnValueOnce(failing).mockReturnValueOnce({ ruleId: 'r1', passed: true, severity: 'ERROR' });
      const ruleEngine: RuleEngine = { loadRulesFor: vi.fn().mockReturnValue(of([{ id: 'r1', expression: 'x', severity: 'ERROR', fields: ['description'] }])), evaluate };
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [{ provide: RULE_ENGINE, useValue: ruleEngine }]);

      component.onFieldBlur();
      expect(component.baseEntityForm.get('description')?.errors?.['ruleViolation']).toBeDefined();

      component.onFieldBlur();
      expect(component.baseEntityForm.get('description')?.errors).toBeNull();
      expect(component.violations()).toEqual([]);
    });

    it('onSubmit() blocks persistence when a rule violation is at ERROR severity', async () => {
      const violation: RuleEvaluationResult = { ruleId: 'r1', passed: false, severity: 'ERROR' };
      const ruleEngine = makeRuleEngine([{ id: 'r1', expression: 'x', severity: 'ERROR' }], () => violation);
      const { component, store, formNavigator } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [{ provide: RULE_ENGINE, useValue: ruleEngine }]);
      const updateSpy = vi.spyOn(store, 'update');
      const navSpy = vi.spyOn(formNavigator, 'navigateBack');

      await component.onSubmit();

      expect(updateSpy).not.toHaveBeenCalled();
      expect(navSpy).not.toHaveBeenCalled();
    });

    it('ngOnDestroy() clears violations and unsubscribes rule loading', async () => {
      const ruleEngine = makeRuleEngine([{ id: 'r1', expression: 'x', severity: 'ERROR', fields: ['description'] }]);
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [{ provide: RULE_ENGINE, useValue: ruleEngine }]);
      const violationsStore = TestBed.inject(RuleViolationsSingletonStore);
      const clearSpy = vi.spyOn(violationsStore, 'clearViolations');
      const ruleSubscription = component['ruleSubscription'];
      if (!ruleSubscription) throw new Error('Expected ruleSubscription to be defined');
      const unsubscribeSpy = vi.spyOn(ruleSubscription, 'unsubscribe');

      component.ngOnDestroy();

      expect(clearSpy).toHaveBeenCalled();
      expect(unsubscribeSpy).toHaveBeenCalled();
    });
  });

  describe('row-level rules:', () => {
    it('shows a row the descriptor forbids changing read-only', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [], { isEditable: () => false });

      expect(component.isReadOnly()).toBe(true);
    });

    it('keeps a row the descriptor allows editable', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [], { isEditable: () => true });

      expect(component.isReadOnly()).toBe(false);
    });

    it('keeps a new row editable whatever the descriptor says', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, true, [], { isEditable: () => false });

      expect(component.isReadOnly()).toBe(false);
    });

    it('forbids deleting a row the descriptor forbids', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, false, [], { isDeletable: () => false });

      expect(component.rowDeletable()).toBe(false);
    });

    it('never forbids deleting a new row', async () => {
      const { component } = await setupFormComponentTest([labelConfig, checkboxConfig], testEntity, true, [], { isDeletable: () => false });

      expect(component.rowDeletable()).toBe(true);
    });
  });

  describe('create-only attributes:', () => {
    const keyConfig = new BaseEntityAttrDescriptor('boolean', FormControlType.CHECKBOX);
    keyConfig.createOnly = true;

    it('fixes the attribute once the entity exists', async () => {
      const { component } = await setupFormComponentTest([keyConfig, labelConfig], testEntity, false);

      expect(component.baseEntityForm.get('boolean')?.disabled).toBe(true);
    });

    it('leaves the attribute open while the entity is new', async () => {
      const { component } = await setupFormComponentTest([keyConfig, labelConfig], testEntity, true);

      expect(component.baseEntityForm.get('boolean')?.disabled).toBe(false);
    });
  });
});
