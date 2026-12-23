import { BaseEntity } from '../base-entity/base-entity';
import { EntityPreviewMode } from '../base-entity-definition/entity-preview-mode';
import { Component, computed, effect, inject, input, InputSignal, OnDestroy, OnInit, signal, Signal, untracked, ViewChild, WritableSignal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NgTemplateOutlet } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { ROUTER_OUTLET_DATA, RouterOutlet } from '@angular/router';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { AbstractAttrDescriptor, FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { BaseFormHostDirective } from './base-form-host.directive';
import { MatCard, MatCardActions, MatCardContent } from '@angular/material/card';
import { MAT_FORM_FIELD_DEFAULT_OPTIONS } from '@angular/material/form-field';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { BaseUrlSegments } from '../base-form-navigator/base-url-segments';
import { BaseEntityFormBuilder } from './base-entity-form.builder';
import { NGXLogger } from '@processpuzzle/util';
import { BaseFormNavigatorSingletonStore } from '../base-form-navigator/base-form-navigator.store';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { EvaluatableRule, PREVIOUS_PAYLOAD_KEY, RULE_ENGINE, RuleEvaluationResult } from '../rule-engine/rule-engine';
import { RuleViolationsSingletonStore } from '../rule-engine/rule-violations.store';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom, Subject, Subscription } from 'rxjs';
import { DeleteConfirmationDialog, DeleteConfirmationDialogData } from '../dialogs/delete-confirmation.dialog';
import { HasUnsavedChanges } from './unsaved-changes/unsaved-changes.guard';
import { UnsavedChangesRegistry } from './unsaved-changes/unsaved-changes.registry';
import { ENTITY_STATE_CONTROL, pendingEntityStateTransitionOf, type PendingEntityStateTransition } from './state/entity-state-control';
import { EmbeddedAggregateAccessor } from '../base-entity-embedded/embedded-aggregate.accessor';
import { readRows } from '../base-entity-embedded/embedded-aggregate';
import { filterAttributeDescriptors } from '../base-entity/filter-attr-descriptor';

@Component({
  selector: 'base-form',
  standalone: true,
  templateUrl: 'base-entity-form.component.html',
  styleUrls: ['./base-entity-form.css'],
  imports: [BaseFormHostDirective, NgTemplateOutlet, ReactiveFormsModule, MatCard, MatCardContent, MatCardActions, MatButton, MatIcon, RouterOutlet],
  providers: [{ provide: MAT_FORM_FIELD_DEFAULT_OPTIONS, useValue: { appearance: 'outline' } }],
})
export class BaseEntityFormComponent<Entity extends BaseEntity> implements OnInit, OnDestroy, HasUnsavedChanges {
  baseEntityForm!: FormGroup;
  entityDescriptor = inject(ROUTER_OUTLET_DATA) as Signal<BaseEntityDescriptor>;
  entity: Signal<Entity> = computed(() => (this.isNewObject() ? this.store().createEntity() : (this.store().loadById(this.entityId()) as Entity)));
  entityId: InputSignal<string> = input.required<string>();
  isAbstract = computed(() => this.entityDescriptor().isAbstract);
  /** A preview of draft definitions over live objects: shown, never saved or deleted — see EntityPreviewMode. */
  /** The entity-wide read-only state: a kind of row that is never edited, or the preview of a draft. */
  entityReadOnly = computed(() => this.entityDescriptor().isReadOnly || this.previewMode.isReadOnly(this.entityDescriptor().entityName));
  /** Whether the row being shown may be changed; a new entity always may. See {@link BaseEntityDescriptorOptions.isEditable}. */
  rowEditable = computed(() => {
    const isEditable = this.entityDescriptor().isEditable;
    return this.isNewObject() || !isEditable || isEditable(this.rowForWriteRules());
  });
  /** Whether the row being shown may be deleted. See {@link BaseEntityDescriptorOptions.isDeletable}. */
  rowDeletable = computed(() => {
    const isDeletable = this.entityDescriptor().isDeletable;
    return this.isNewObject() || !isDeletable || isDeletable(this.rowForWriteRules());
  });
  /**
   * The row as the write rules see it. An embedded row carries no `canWrite` of its own; the server reports it on
   * the containing document, which is what is saved, so the row takes the document's.
   */
  private rowForWriteRules = computed<Entity>(() => {
    const entity = this.entity();
    if (!this.entityDescriptor().isEmbedded || (entity as { canWrite?: boolean } | undefined)?.canWrite !== undefined) return entity;
    const owner = this.embeddedAggregateAccessor.resolve(this.entityDescriptor().entityName)?.rootPayload as { canWrite?: boolean } | undefined;
    return { ...entity, canWrite: owner?.canWrite } as Entity;
  });
  isReadOnly = computed(() => this.entityReadOnly() || !this.rowEditable());
  isNewObject = computed(() => this.entityId() === BaseUrlSegments.NewEntity);
  store: Signal<BaseEntityStoreApi<Entity>> = computed(() => this.entityDescriptor().store as BaseEntityStoreApi<Entity>);
  @ViewChild(BaseFormHostDirective, { static: true, read: BaseFormHostDirective }) componentHost!: BaseFormHostDirective;

  /**
   * True while an embedded child's screen is open below this form. This form keeps running — that is what
   * carries its unsaved edits across the round trip — but it gives up the surface to the child.
   */
  readonly hasActiveEmbeddedChild: WritableSignal<boolean> = signal(false);
  violations: WritableSignal<RuleEvaluationResult[]> = signal([]);
  hasErrorViolations = computed(() => this.violations().some((v) => v.severity === 'ERROR'));
  // Reactive Save-button state: recomputes on any form value/status/pristine change so it also refreshes under
  // zoneless change detection, where a bare `baseEntityForm.dirty` binding stays stale after signal-less mutations
  // (e.g. the components-list navigator flow that only calls setValue()/markAsDirty()).
  saveDisabled!: Signal<boolean>;
  /**
   * Edits made here, or staged in this entity's document by an embedded child or a relationship, that only
   * this form's Save persists. Read by the status bar indicator and by the leave guard.
   */
  hasUnsavedChanges!: Signal<boolean>;

  private readonly entityFormBuilder = inject(BaseEntityFormBuilder<Entity>);
  private readonly embeddedAggregateAccessor = inject(EmbeddedAggregateAccessor);
  private readonly entityStateControl = inject(ENTITY_STATE_CONTROL, { optional: true });
  private readonly formBuilder = inject(FormBuilder);
  protected readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly logger = inject(NGXLogger);
  private readonly ruleEngine = inject(RULE_ENGINE, { optional: true });
  private readonly violationsStore = inject(RuleViolationsSingletonStore);
  private readonly previewMode = inject(EntityPreviewMode);
  private readonly dialog = inject(MatDialog);
  private readonly unsavedChanges = inject(UnsavedChangesRegistry);
  private unregisterUnsavedChanges: (() => void) | undefined;
  private readonly submitting = signal(false);
  /** Set by Cancel, Delete and a finished Save: leaving is then intended, so the guard stays silent. */
  private leaveWithoutAsking = false;
  private rules: EvaluatableRule[] = [];
  private readonly fieldsWithRuleErrors = new Set<string>();
  private readonly ruleLoad$ = new Subject<void>();
  private ruleSubscription: Subscription | undefined;

  constructor() {
    this.baseEntityForm = this.formBuilder.group({});
    const formEvents = toSignal(this.baseEntityForm.events, { initialValue: null });
    this.hasUnsavedChanges = computed(() => {
      formEvents();
      if (this.isReadOnly() || this.isAbstract()) return false;
      return this.baseEntityForm.dirty || (!this.isNewObject() && this.store().hasStagedChanges(this.entityId()));
    });
    this.saveDisabled = computed(() => {
      formEvents(); // establishes the reactive dependency; child setValue()/markAsDirty() bubble value/status events to the parent group
      return this.baseEntityForm.invalid || !this.hasUnsavedChanges() || this.isAbstract() || this.isReadOnly() || this.hasErrorViolations() || this.submitting();
    });
    this.unregisterUnsavedChanges = this.unsavedChanges.register(this.hasUnsavedChanges);
    this.registerEffects();
  }

  // region angular lifecycle hooks
  ngOnInit(): void {
    this.formNavigator.setEntityName(this.entityDescriptor().entityName);
    this.formNavigator.determineActiveRouteSegment();
    this.logger.info('BaseEntityFormComponent initialized with: ', { entityDescriptor: this.entityDescriptor() });
    this.loadRules();
  }

  ngOnDestroy(): void {
    // A picker round trip temporarily destroys this form; keep staged changes for the form that will be restored on return.
    // Otherwise, leaving without Save discards staged changes by re-reading the entity.
    this.unregisterUnsavedChanges?.();
    if (!this.formNavigator.hasRoundTrip()) void this.discardStagedChanges();
    this.ruleSubscription?.unsubscribe();
    this.ruleLoad$.complete();
    this.clearFieldRuleErrors();
    this.violationsStore.clearViolations();
  }
  // endregion

  // region event handlers
  async onCancel() {
    this.leaveWithoutAsking = true;
    this.store().setCurrentEntity(undefined);
    await this.discardStagedChanges();
    await this.navigateBack();
  }

  /** Whether the row shown is a retired record of a shared type; it can be reinstated where the entity offers it. */
  isRetired = computed(() => !this.isNewObject() && !!(this.entity() as { retiredAt?: string } | undefined)?.retiredAt);
  canReinstate = computed(() => {
    const canWrite = (this.entity() as { canWrite?: boolean } | undefined)?.canWrite;
    return this.isRetired() && !this.entityReadOnly() && canWrite !== false && !!this.entityDescriptor().reinstate;
  });

  async onReinstate() {
    const reinstate = this.entityDescriptor().reinstate;
    if (!reinstate || !this.canReinstate()) return;
    await firstValueFrom(reinstate(this.entityId()));
    await this.store().reload(this.entityId());
  }

  async onDelete() {
    if (this.isReadOnly()) return;
    this.leaveWithoutAsking = true;
    await this.store().delete(this.entityId());
    await this.navigateBack();
  }

  onFieldBlur(): void {
    this.evaluateRules();
  }

  async onSubmit() {
    // The button is disabled; Enter in a field submits the form regardless.
    if (this.isReadOnly() || this.submitting()) return;
    this.submitting.set(true);
    try {
      const pendingTransition = this.pendingStateTransition();
      const objectToSave = { ...this.entity(), ...this.baseEntityForm.value };
      this.evaluateRules(objectToSave);
      if (this.hasErrorViolations()) return;
      this.store().setCurrentEntity(undefined);
      let saved: Entity | undefined;
      if (this.isNewObject()) saved = await this.store().add(objectToSave);
      else if (!pendingTransition || this.hasOrdinaryChanges(new Set(this.stateAttributes().map((attribute) => attribute.attrName)))) saved = await this.store().update(objectToSave);
      else saved = this.entity();
      // Refused — by a rule the server enforces, a conflict, the network: the edits stay on the form, and the
      // store's error says why.
      if (saved === undefined) {
        this.restoreCurrentEntityAfterFailedSave();
        return;
      }
      if (pendingTransition && !(await this.firePendingStateTransition(saved, pendingTransition))) return;
      // Saved: should navigating away fail, the form must not keep offering Save for edits already persisted.
      this.baseEntityForm.markAsPristine();
      await this.navigateBack();
    } finally {
      this.submitting.set(false);
    }
  }

  /** The route's `canDeactivate` question: asks the user before unsaved changes are thrown away. */
  async confirmLeave(): Promise<boolean> {
    if (this.leaveWithoutAsking || !this.hasUnsavedChanges()) return true;
    // A round trip to a list to choose from is under way: this form keeps its values under its own entity, to be given
    // back when it is shown again. Nothing is lost by going, so there is nothing to ask.
    if (this.formNavigator.hasRoundTrip()) {
      this.formNavigator.keepFormSnapshot(this.entityDescriptor().entityName, this.baseEntityForm.getRawValue());
      return true;
    }

    const dialogData: DeleteConfirmationDialogData = {
      titleKey: 'base_entity.unsaved_changes_dialog.title',
      contentKey: 'base_entity.unsaved_changes_dialog.content',
      cancelButtonKey: 'base_entity.unsaved_changes_dialog.cancel_button',
      confirmButtonKey: 'base_entity.unsaved_changes_dialog.leave_button',
    };
    return (await firstValueFrom(this.dialog.open(DeleteConfirmationDialog, { data: dialogData }).afterClosed(), { defaultValue: false })) === true;
  }
  // endregion

  // region protected, private helper methods
  private stateAttributes(attributes: AbstractAttrDescriptor[] = this.entityDescriptor().attrDescriptors): BaseEntityAttrDescriptor[] {
    return attributes.flatMap((attribute) => {
      if (attribute instanceof BaseEntityAttrDescriptor && attribute.formControlType === FormControlType.STATE) return [attribute];
      const nested = (attribute as { attrDescriptors?: AbstractAttrDescriptor[] }).attrDescriptors;
      return nested ? this.stateAttributes(nested) : [];
    });
  }

  private pendingStateTransition(): { attrName: string; transition: PendingEntityStateTransition } | undefined {
    for (const attribute of this.stateAttributes()) {
      const transition = pendingEntityStateTransitionOf(this.baseEntityForm.get(attribute.attrName)?.getRawValue());
      if (transition) return { attrName: attribute.attrName, transition };
    }
    return undefined;
  }

  private restoreCurrentEntityAfterFailedSave(): void {
    if (!this.isNewObject()) this.store().setCurrentEntity(this.entityId());
  }

  private async firePendingStateTransition(
    saved: Entity,
    pendingTransition: { attrName: string; transition: PendingEntityStateTransition },
  ): Promise<boolean> {
    const version = Number((saved as { version?: number }).version ?? 0);
    const fired = await this.entityStateControl?.fireTransition?.(this.entityDescriptor().entityName, this.entityId(), pendingTransition.transition, version);
    const reloaded = await this.store().reload(this.entityId());
    let stateValue: unknown;
    if (reloaded) stateValue = Reflect.get(reloaded, pendingTransition.attrName);
    else if (fired) stateValue = pendingTransition.transition.targetStateKey;
    else stateValue = Reflect.get(this.entity(), pendingTransition.attrName);
    this.baseEntityForm.get(pendingTransition.attrName)?.reset(stateValue, { emitEvent: false });
    if (fired) return true;
    this.store().setCurrentEntity(this.entityId());
    return false;
  }

  private hasOrdinaryChanges(stateAttributes: Set<string>): boolean {
    if (Object.entries(this.baseEntityForm.controls).some(([name, control]) => !stateAttributes.has(name) && control.dirty)) return true;
    return !this.isNewObject() && this.store().hasStagedChanges(this.entityId());
  }

  /**
   * Drops the embedded-child changes staged in this entity's document (see `BaseEntityStoreApi.stage`) by
   * re-reading it, so an abandoned edit cannot later pass for a saved one. A new object has no document yet.
   */
  private async discardStagedChanges(): Promise<void> {
    if (this.isNewObject() || !this.store().hasStagedChanges(this.entityId())) return;
    await this.store().reload(this.entityId());
  }

  /**
   * Leaving an embedded child goes to the form of the entity that contains it. Only a fallback: a drill-down
   * already records where it came from. It is a page opened straight on its URL — a deep link, a reload —
   * that has nothing recorded, and would otherwise land on the child's own list.
   *
   * The navigator's entity name is re-claimed first: it is a singleton, and an embedded child opened below
   * this form — which outlives the child, so `ngOnInit` does not run again — leaves the child's name behind.
   * The list fallback would then aim at the child's list, which an embedded type does not have.
   */
  private async navigateBack(): Promise<void> {
    this.formNavigator.setEntityName(this.entityDescriptor().entityName);
    await this.formNavigator.navigateBack(this.entityDescriptor().isEmbedded ? this.formNavigator.determineOwnerUrl() : undefined);
  }

  private evaluateRules(candidate?: Entity | Record<string, unknown>): void {
    const ruleEngine = this.ruleEngine;
    if (!ruleEngine || this.rules.length === 0) return;
    const target: Record<string, unknown> = { ...(candidate ?? { ...this.entity(), ...this.baseEntityForm.value }) };
    if (!this.isNewObject()) target[PREVIOUS_PAYLOAD_KEY] = this.entity();
    const results = this.rules.map((rule) => ruleEngine.evaluate(target, rule));
    const failing = results.filter((r) => !r.passed);
    this.violations.set(failing);
    this.violationsStore.setViolations(this.entityDescriptor().entityName, failing);
    this.applyFieldRuleErrors(failing);
  }

  private applyFieldRuleErrors(violations: RuleEvaluationResult[]): void {
    this.clearFieldRuleErrors();
    const perField = new Map<string, RuleEvaluationResult[]>();
    for (const violation of violations) {
      for (const field of violation.fields ?? []) {
        const list = perField.get(field) ?? [];
        list.push(violation);
        perField.set(field, list);
      }
    }
    for (const [field, list] of perField) {
      const control = this.baseEntityForm.get(field);
      if (!control) continue;
      const message = list.map((v) => v.message ?? v.error ?? v.ruleId).join('\n');
      const severity = list.some((v) => v.severity === 'ERROR') ? 'ERROR' : list[0].severity;
      const existing = control.errors ?? {};
      control.setErrors({ ...existing, ruleViolation: { message, severity } });
      control.markAsTouched();
      this.fieldsWithRuleErrors.add(field);
    }
  }

  private clearFieldRuleErrors(): void {
    for (const field of this.fieldsWithRuleErrors) {
      const control = this.baseEntityForm.get(field);
      if (!control) continue;
      const errors = { ...control.errors };
      delete errors['ruleViolation'];
      control.setErrors(Object.keys(errors).length ? errors : null);
    }
    this.fieldsWithRuleErrors.clear();
  }

  private loadRules(): void {
    if (!this.ruleEngine) return;
    const context = this.entityDescriptor().entityName;
    this.ruleSubscription = this.ruleEngine.loadRulesFor(context).subscribe({
      next: (rules) => {
        this.rules = rules;
        this.logger.info(`BaseEntityFormComponent loaded ${rules.length} rule(s) for context "${context}"`);
      },
      error: (err) => this.logger.warn(`BaseEntityFormComponent failed to load rules for "${context}"`, err),
    });
  }

  /**
   * A key chosen at creation is fixed once the entity exists. Disabled controls are left out of the save, so the
   * key is not sent again, and the backend keeps the one it stored.
   */
  private disableCreateOnlyAttributes(): void {
    if (this.isNewObject()) return;
    const createOnly = (attrs: AbstractAttrDescriptor[]): string[] =>
      attrs.flatMap((attr) => {
        const nested = (attr as { attrDescriptors?: AbstractAttrDescriptor[] }).attrDescriptors ?? [];
        const own = attr instanceof BaseEntityAttrDescriptor && attr.createOnly ? [attr.attrName] : [];
        return [...own, ...createOnly(nested)];
      });
    createOnly(this.entityDescriptor().attrDescriptors).forEach((name) => this.baseEntityForm.get(name)?.disable({ emitEvent: false }));
  }

  /** Gives a new embedded row its next sequence index before the form is built and made saveable. */
  private assignEmbeddedIndex(initialValues: Record<string, unknown> | undefined): BaseEntityAttrDescriptor | undefined {
    if (!this.isNewObject() || !this.entityDescriptor().isEmbedded) return undefined;
    const indexAttribute = filterAttributeDescriptors(this.entityDescriptor().attrDescriptors).find(
      (attribute): attribute is BaseEntityAttrDescriptor => attribute instanceof BaseEntityAttrDescriptor && attribute.attrName === 'index' && attribute.required,
    );
    if (!indexAttribute) return undefined;

    const currentValue = initialValues && Object.hasOwn(initialValues, indexAttribute.attrName) ? initialValues[indexAttribute.attrName] : Reflect.get(this.entity(), indexAttribute.attrName);
    if (currentValue !== undefined && currentValue !== null) return undefined;

    const aggregate = this.embeddedAggregateAccessor.resolve(this.entityDescriptor().entityName);
    const rows = aggregate ? readRows(aggregate.rootPayload, aggregate.context.path, aggregate.context.attrName) : [];
    const nextIndex = rows.reduce((highest, row) => {
      const value = (row as Record<string, unknown>)[indexAttribute.attrName];
      return typeof value === 'number' && Number.isFinite(value) ? Math.max(highest, value) : highest;
    }, 0) + 1;

    if (initialValues) initialValues[indexAttribute.attrName] = nextIndex;
    return indexAttribute;
  }

  private registerEffects(): void {
    effect(() => {
      if (this.entityId() && this.entityDescriptor() && this.entity())
        untracked(() => {
          const initialValues = this.formNavigator.popFormSnapshot(this.entityDescriptor().entityName) ?? {};
          const generatedIndex = this.assignEmbeddedIndex(initialValues);
          this.entityFormBuilder.buildForm(
            this.componentHost.viewContainerRef,
            this.baseEntityForm,
            this.store(),
            this.entityDescriptor().attrDescriptors,
            this.entity,
            this.entityDescriptor().entityName,
            initialValues,
          );
          if (generatedIndex) this.baseEntityForm.get(generatedIndex.attrName)?.markAsDirty();
          this.disableCreateOnlyAttributes();
        });
    });

    // Keyed by the route segment, not by `entity().id`: the two agree for every entity the store keys by
    // `id` — the row was found by that segment — but an embedded row may carry no id at all, and passing
    // its `undefined` would clear the selection instead of making the row current.
    effect(() => {
      const entity = this.entity();
      // A new object has no row to be current. For a saved one the store is asked even when the loaded rows do not
      // hold it (it is beyond the first page of the list, or the list has not arrived), and finds it by its key.
      if (this.isNewObject()) this.store().setCurrentEntity(undefined);
      else if (entity || this.entityId()) this.store().setCurrentEntity(this.entityId());
    });
  }
  // endregion
}
