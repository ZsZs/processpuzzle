import { InjectionToken } from '@angular/core';
import type { BaseEntityDescriptor } from '../../base-entity/base-entity.descriptor';

/** Attribute names which a host wants to keep visible but not editable on an entity's form. */
export interface EntityReadOnlyAttributes {
  readOnlyAttributesOf(descriptor: BaseEntityDescriptor): Promise<string[]> | string[];
}

export const ENTITY_READ_ONLY_ATTRIBUTES = new InjectionToken<EntityReadOnlyAttributes>('ENTITY_READ_ONLY_ATTRIBUTES');