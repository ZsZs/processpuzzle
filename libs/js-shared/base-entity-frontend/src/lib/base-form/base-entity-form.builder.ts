import { DirectiveWithBindings, inject, Injectable, inputBinding, Signal, Type, ViewContainerRef } from '@angular/core';
import { MatTooltip } from '@angular/material/tooltip';
import { TranslocoService } from '@jsverse/transloco';
import { AbstractAttrDescriptor, FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseFormControlComponent } from './base-form-control.component';
import { AbstractControl, FormArray, FormControl, FormGroup, Validators } from '@angular/forms';
import { KeyValuePairComponent } from './key-value-pair/key-value-pair.component';
import { ArtifactComponent } from './artifact/artifact.component';
import { AvatarComponent } from './avatar/avatar.component';
import { StaticImageComponent } from './static-image/static-image.component';
import { LabelComponent } from './label/label.component';
import { DatepickerComponent } from './datepicker/datepicker.component';
import { ForeignKeyComponent } from './foreign-key/foreign-key.component';
import { TextboxComponent } from './textbox/textbox.component';
import { DropdownComponent } from './dropdown/dropdown.component';
import { CheckboxComponent } from './checkbox/checkbox.component';
import { RadioComponent } from './radio/radio.component';
import { TextareaComponent } from './textarea/textarea.component';
import { FlexBoxComponent } from './flex-box/flex-box.component';
import { TagsComponent } from './tags/tags.component';
import { CommentsComponent } from './comments/comments.component';
import { AddressComponent } from './address/address.component';
import { GeoLocationComponent } from './geo-location/geo-location.component';
import { TrackingComponent } from './tracking/tracking.component';
import { LinkComponent } from './link/link.component';
import { DimensionsComponent } from './fundamental-types/dimensions.component';
import { MoneyComponent } from './fundamental-types/money.component';
import { QuantityComponent } from './fundamental-types/quantity.component';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { FlexboxDescriptor } from '../base-entity/flexboxDescriptor';
import { ComponentsListComponent } from './components/components-list.component';
import { EmbeddedComponentsListComponent } from './embedded-components/embedded-components-list.component';
import { EmbeddedListComponent } from './embedded-list/embedded-list.component';
import { EmbeddedObjectComponent } from './embedded-object/embedded-object.component';
import { RelatedEntitiesListComponent } from './related-entities/related-entities-list.component';
import { NGXLogger } from '@processpuzzle/util';
import { LookupComponent } from './lookup/lookup.component';
import { TitleComponent } from './title/title.component';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { translateLabel } from '../i18n/entity-label.pipe';
import { ENTITY_STATE_CONTROL } from './state/entity-state-control';
import { ENTITY_CALCULATED_CONTROL } from './calculated/entity-calculated-control';
import { ENTITY_REFERENCE_CONTROLS } from './reference/entity-reference-control';

type AnyFormControlComponent = Type<BaseFormControlComponent<BaseEntity>>;

const FORM_CONTROL_COMPONENTS: Readonly<Partial<Record<FormControlType, AnyFormControlComponent>>> = {
  [FormControlType.ADDITIONAL_PROPERTIES]: KeyValuePairComponent,
  [FormControlType.ADDRESS]: AddressComponent,
  [FormControlType.ARTIFACT]: ArtifactComponent,
  [FormControlType.AVATAR]: AvatarComponent,
  [FormControlType.STATIC_IMAGE]: StaticImageComponent,
  [FormControlType.CHECKBOX]: CheckboxComponent,
  [FormControlType.COMMENTS]: CommentsComponent,
  [FormControlType.GEO_LOCATION]: GeoLocationComponent,
  [FormControlType.TRACKING]: TrackingComponent,
  [FormControlType.LINK]: LinkComponent,
  [FormControlType.COMPONENTS]: ComponentsListComponent,
  [FormControlType.DATE]: DatepickerComponent,
  [FormControlType.DIMENSIONS]: DimensionsComponent,
  [FormControlType.DROPDOWN]: DropdownComponent,
  [FormControlType.EMBEDDED_COMPONENTS]: EmbeddedComponentsListComponent,
  [FormControlType.EMBEDDED_LIST]: EmbeddedListComponent,
  [FormControlType.EMBEDDED_OBJECT]: EmbeddedObjectComponent,
  [FormControlType.LABEL]: LabelComponent,
  [FormControlType.CREATION_TIME]: LabelComponent,
  [FormControlType.LOOKUP]: LookupComponent,
  [FormControlType.MONEY]: MoneyComponent,
  [FormControlType.QUANTITY]: QuantityComponent,
  [FormControlType.RADIO]: RadioComponent,
  [FormControlType.RELATED_ENTITIES]: RelatedEntitiesListComponent,
  [FormControlType.TEXTAREA]: TextareaComponent,
  [FormControlType.FLEX_BOX]: FlexBoxComponent,
  [FormControlType.FOREIGN_KEY]: ForeignKeyComponent,
  [FormControlType.TAGS]: TagsComponent,
  [FormControlType.TEXT_BOX]: TextboxComponent,
  [FormControlType.TITLE]: TitleComponent,
};

@Injectable({ providedIn: 'root' })
export class BaseEntityFormBuilder<Entity extends BaseEntity> {
  private readonly logger = inject(NGXLogger);
  // Optional so a host without transloco still gets a working form — its tooltips fall back to `description`.
  private readonly transloco = inject(TranslocoService, { optional: true });
  private readonly stateControl = inject(ENTITY_STATE_CONTROL, { optional: true });
  private readonly calculatedControl = inject(ENTITY_CALCULATED_CONTROL, { optional: true });
  private readonly referenceControls = inject(ENTITY_REFERENCE_CONTROLS, { optional: true }) ?? [];

  // region public methods
  public buildForm(
    viewContainerRef: ViewContainerRef,
    baseEntityForm: FormGroup,
    store: BaseEntityStoreApi<Entity>,
    attrDescriptors: AbstractAttrDescriptor[],
    entity: Signal<Entity>,
    entityName: string,
    initialValues?: Record<string, unknown>,
  ): void {
    this.logger.trace('Starting to build form for: ', { attrDescriptors: attrDescriptors });
    viewContainerRef.clear();
    attrDescriptors.forEach((column: AbstractAttrDescriptor) => {
      this.logger.trace('Processing column: ', column.attrName);
      const formControlType = this.createFormControl(column);
      if (formControlType) {
        if (column instanceof BaseEntityAttrDescriptor) {
          const currentAttrValue = initialValues != null && Object.hasOwn(initialValues, column.attrName) ? initialValues[column.attrName] : Reflect.get(entity(), column.attrName);
          baseEntityForm.addControl(column.attrName, this.createFormControlFor(column, currentAttrValue));

          // Inputs as bindings rather than `setInput`: Angular refuses `setInput` on a component created with
          // binding functions, and the tooltip directive needs those. Each is a snapshot taken here, as before.
          const currentEntity = entity();
          const componentRef = viewContainerRef.createComponent<BaseFormControlComponent<Entity>>(formControlType, {
            bindings: [inputBinding('config', () => column), inputBinding('entity', () => currentEntity), inputBinding('entityName', () => entityName), inputBinding('value', () => currentAttrValue)],
            directives: this.tooltipFor(column),
          });
          componentRef.instance.formGroup = baseEntityForm;
          componentRef.instance.store = store;
          componentRef.instance.formBuilder = this;
        } else if (column instanceof FlexboxDescriptor) {
          const componentRef = viewContainerRef.createComponent<BaseFormControlComponent<Entity>>(formControlType);
          componentRef.setInput('config', column as unknown as BaseEntityAttrDescriptor);
          componentRef.setInput('entity', entity());
          componentRef.setInput('entityName', entityName);
          componentRef.instance.formGroup = baseEntityForm;
          componentRef.instance.store = store;
          componentRef.instance.formBuilder = this;
          this.buildForm((componentRef.instance as FlexBoxComponent<Entity>).flexBoxHost.viewContainerRef, baseEntityForm, store, column.attrDescriptors, entity, entityName, initialValues);
        } else throw new Error('Undefined subclass of AbstractAttrDescriptor');
      }
    });
  }

  // endregion

  // region protected, private helper methods
  /**
   * The tooltip of one control, attached to the control's host element so that every control type — the
   * ones base-entity ships and the CUSTOM ones it cannot know — gets it without a template change.
   *
   * The message is read from {@link AbstractAttrDescriptor.tooltipI18nKey}, falling back to the
   * descriptor's `description` (which is also what an entity authored as metadata carries). The binding is a
   * getter, re-read on every change detection, so a language switch or a lazily-loaded scope shows up without
   * rebuilding the form. An attribute with neither a key nor a description gets no tooltip directive at all;
   * an empty message is one MatTooltip never opens.
   */
  private tooltipFor(column: BaseEntityAttrDescriptor): DirectiveWithBindings<MatTooltip>[] {
    const key = column.tooltipI18nKey();
    const fallback = column.description ?? '';
    if (!key && !fallback) return [];
    const message = () => (this.transloco ? translateLabel(this.transloco, key, fallback) : fallback);
    return [{ type: MatTooltip, bindings: [inputBinding('matTooltip', message), inputBinding('matTooltipPosition', () => 'above'), inputBinding('matTooltipShowDelay', () => 500)] }];
  }

  private createFormControlFor(column: BaseEntityAttrDescriptor, currentAttrValue: unknown): AbstractControl {
    if (column.formControlType === FormControlType.EMBEDDED_OBJECT) {
      return new FormGroup({});
    }
    if (column.formControlType === FormControlType.EMBEDDED_LIST) {
      const validators = [];
      if (column.required) validators.push(Validators.required);
      return new FormArray<FormGroup>([], validators);
    }
    const validators = [];
    if (column.required) validators.push(Validators.required);
    // `Validators.pattern` on an empty value passes, so an optional patterned field stays optional — the two
    // validators compose rather than one implying the other.
    if (column.pattern) validators.push(Validators.pattern(column.pattern));

    // A STATE control is always disabled, and that is what keeps it out of the PUT: `BaseEntityFormComponent` saves
    // `form.value`, which leaves disabled controls out. The state changes only by firing a transition.
    // A CALCULATED control is disabled for the same reason: the stored value stays out of the PUT, and the backend
    // keeps what a calculation wrote anyway.
    const disabled = column.disabled || column.formControlType === FormControlType.STATE || column.formControlType === FormControlType.CALCULATED || column.formControlType === FormControlType.CREATION_TIME;
    return new FormControl({ value: currentAttrValue, disabled }, validators);
  }

  private createFormControl(column: AbstractAttrDescriptor): Type<BaseFormControlComponent<Entity>> {
    const referenceControl =
      column.formControlType === FormControlType.FOREIGN_KEY
        ? (this.referenceControls.find((control) => control.linkedEntityType === (column as BaseEntityAttrDescriptor).linkedEntityType)?.component as AnyFormControlComponent | undefined)
        : undefined;
    const componentType =
      column.formControlType === FormControlType.CUSTOM
        ? (column as BaseEntityAttrDescriptor).component
        : referenceControl ?? this.componentOf(column.formControlType);
    if (!componentType) throw new Error('Undefined form control type');
    return componentType as unknown as Type<BaseFormControlComponent<Entity>>;
  }

  private componentOf(formControlType: FormControlType): AnyFormControlComponent | undefined {
    if (formControlType === FormControlType.STATE) return (this.stateControl?.component as AnyFormControlComponent | undefined) ?? LabelComponent;
    if (formControlType === FormControlType.CALCULATED) return (this.calculatedControl?.component as AnyFormControlComponent | undefined) ?? LabelComponent;
    return FORM_CONTROL_COMPONENTS[formControlType];
  }

  // endregion
}
