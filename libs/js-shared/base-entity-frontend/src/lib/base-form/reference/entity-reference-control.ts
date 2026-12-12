import { InjectionToken, Type } from '@angular/core';

/** A control owned by the feature that owns a referenced entity type, rather than by base-entity. */
export interface EntityReferenceControl {
  linkedEntityType: string;
  /** A `BaseFormControlComponent` subclass. Typed loosely to avoid importing the form layer here. */
  component: Type<unknown>;
}

/** Components registered here replace the generic FOREIGN_KEY control for their linked entity type. */
export const ENTITY_REFERENCE_CONTROLS = new InjectionToken<readonly EntityReferenceControl[]>('ENTITY_REFERENCE_CONTROLS');