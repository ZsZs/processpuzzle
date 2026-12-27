import { inject, Injectable } from '@angular/core';
import { TranslocoService } from '@jsverse/transloco';
import { injectActiveLang } from '@processpuzzle/util';
import { FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { createTestId } from '../base-entity/base-entity-utility';
import { formatDateAttrValue } from '../base-entity/date-format';
import { filterAttributeDescriptors } from '../base-entity/filter-attr-descriptor';
import { rowId } from '../base-entity-embedded/embedded-aggregate';
import { EmbeddedBreadcrumbLevel } from '../base-entity-embedded/embedded-route-context';
import { BaseEntityDescriptorRegistry } from '../base-entity-facade/base-entity-descriptor.registry';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { ForeignKeyLabels } from '../base-form/foreign-key/foreign-key-labels';
import { BaseFormNavigatorSingletonStore } from '../base-form-navigator/base-form-navigator.store';
import { BaseUrlSegments } from '../base-form-navigator/base-url-segments';
import { translateLabel } from '../i18n/entity-label.pipe';
import type { ActiveWorkingContext } from '../working-context/working-context.service';
import { BreadcrumbStrategy, EntityCrumb } from './breadcrumb.strategy';

/** The plain breadcrumb: one crumb per entity the URL walks through, each a link to that entity's own form. */
@Injectable({ providedIn: 'root' })
export class EntityBreadcrumbService implements BreadcrumbStrategy {
  private readonly descriptorRegistry = inject(BaseEntityDescriptorRegistry);
  private readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly transloco = inject(TranslocoService);
  private readonly foreignKeyLabels = inject(ForeignKeyLabels);
  private readonly activeLang = injectActiveLang();

  contexts(): ActiveWorkingContext[] {
    return [];
  }

  crumbs(own: BaseEntityDescriptor): EntityCrumb[] {
    return this.crumbsFrom(own, 0);
  }

  /**
   * The crumbs of the levels from `first` on. With no level left, such as a route that names no entity, there is the
   * single crumb of `own`, described by its own descriptor.
   */
  crumbsFrom(own: BaseEntityDescriptor, first: number): EntityCrumb[] {
    const levels = this.formNavigator.breadcrumb();
    if (levels.length <= first) return [this.crumb(own.entityName, this.titleOf(own), own, first)];

    // The own descriptor wins for its own entity: it is the instance the status bar was configured with.
    const descriptors = levels.map((level) => (level.entityName === own.entityName ? own : this.descriptorRegistry.getDescriptor(level.entityName)));
    return levels.slice(first).map((level, offset) => {
      const index = first + offset;
      return this.crumb(level.entityName, this.levelTitle(level, descriptors[index], descriptors[index - 1]), descriptors[index], index);
    });
  }

  /**
   * Explicit {@link BaseEntityDescriptor.entityTitle} wins when set; otherwise the title is the value of
   * the current entity's identifying attribute ({@link BaseEntityDescriptor.titleAttrName}).
   */
  titleOf(descriptor: BaseEntityDescriptor): string {
    const currentEntity = this.storeOf(descriptor)?.currentEntity() as Record<string, unknown> | undefined;
    return this.explicitTitle(descriptor) || this.identifyingValue(descriptor, currentEntity);
  }

  // region private helper methods
  private crumb(entityName: string, title: string, descriptor: BaseEntityDescriptor | undefined, levelIndex: number): EntityCrumb {
    return {
      entityName,
      title,
      label: descriptor ? translateLabel(this.transloco, descriptor.i18nKey(), descriptor.entityName) : entityName,
      testId: createTestId(entityName, 'breadcrumb'),
      levelIndex,
    };
  }

  /**
   * Explicit {@link BaseEntityDescriptor.entityTitle} wins when set; otherwise the level's row is looked up
   * in the entity's own store and labelled by its identifying attribute
   * ({@link BaseEntityDescriptor.titleAttrName}). A row that cannot be found — one still being created, or a
   * level whose store has not loaded — is named by its key, and failing that by its entity.
   */
  private levelTitle(level: EmbeddedBreadcrumbLevel, descriptor: BaseEntityDescriptor | undefined, owner: BaseEntityDescriptor | undefined): string {
    if (!descriptor) return level.entityId ?? level.entityName;

    const title = this.explicitTitle(descriptor) || this.identifyingValue(descriptor, this.rowOf(level, descriptor, owner));
    if (title.length > 0) return title;

    return level.entityId && level.entityId !== BaseUrlSegments.NewEntity ? level.entityId : translateLabel(this.transloco, descriptor.i18nKey(), descriptor.entityName);
  }

  /**
   * The row a level stands for, read from that entity's store.
   *
   * `loadById` is deliberately not used: it records a selection, and this runs inside a computed. An
   * embedded row may be keyed by an attribute other than `id` — the owner's attribute descriptor is what
   * declares which ({@link rowId}).
   */
  private rowOf(level: EmbeddedBreadcrumbLevel, descriptor: BaseEntityDescriptor, owner: BaseEntityDescriptor | undefined): Record<string, unknown> | undefined {
    const store = this.storeOf(descriptor);
    const currentEntity = store?.currentEntity() as Record<string, unknown> | undefined;
    if (level.entityId === undefined) return currentEntity;

    const embeddedAttribute = owner?.embeddedAttrFor(level.entityName);
    const rows = (store?.entities() ?? []) as Record<string, unknown>[];
    return rows.find((row) => rowId(row, embeddedAttribute?.referenceIdField, embeddedAttribute?.referenceIdFieldFallback) === level.entityId) ?? currentEntity;
  }

  /**
   * A date title reads in its attribute's style and the active language, as it does in the list. A foreign key's
   * value is the linked object's id, so it is labelled as the list labels it, from the row's snapshot when needed.
   */
  private identifyingValue(descriptor: BaseEntityDescriptor, row: Record<string, unknown> | undefined): string {
    const attrName = descriptor.titleAttrName();
    const value = attrName ? row?.[attrName] : undefined;
    if (value == null) return '';

    const attr = filterAttributeDescriptors(descriptor.attrDescriptors).find((candidate) => candidate.attrName === attrName);
    if (attr?.formControlType === FormControlType.FOREIGN_KEY && attr.linkedEntityType !== undefined) {
      return this.foreignKeyLabels.labelOf(attr.linkedEntityType, value, undefined, row?.[`${attrName}$snapshot`] as Record<string, unknown> | undefined);
    }
    return formatDateAttrValue(value, attr, this.activeLang()) ?? String(value);
  }

  private explicitTitle({ entityTitle }: BaseEntityDescriptor): string {
    return typeof entityTitle === 'function' ? entityTitle() : entityTitle;
  }

  private storeOf(descriptor: BaseEntityDescriptor): BaseEntityStoreApi<BaseEntity> | undefined {
    return descriptor.store as BaseEntityStoreApi<BaseEntity> | undefined;
  }
  // endregion
}
