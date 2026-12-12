import type { BaseEntity } from './base-entity';
import type { TemplateRef, Type } from '@angular/core';
import type { Route, Routes } from '@angular/router';
import type { Observable } from 'rxjs';
import { FormControlType, type AbstractAttrDescriptor } from './abstact-attr.descriptor';
import type { BaseEntityAttrDescriptor } from './base-entity-attr.descriptor';
import { filterAttributeDescriptors } from './filter-attr-descriptor';
import { createTestId, toI18nKey } from './base-entity-utility';

export type EntityTitle = string | (() => string);
export type ExtraFormActionsTemplate = () => TemplateRef<unknown> | undefined;

/**
 * A screen of this entity beyond the generic List and Details, contributed by the feature that owns the
 * entity: `Document` adds a content editor, and a workflow definition is expected to add its diagram.
 *
 * Declared on the descriptor rather than wired into `BaseEntityTabsComponent` so the framework stays
 * ignorant of what any one feature needs a third screen *for* — the same reason
 * {@link ExtraFormActionsTemplate} lives here. One and the same value has to be handed to
 * `baseEntityRoutes` (which mounts `:entityId/<segment>`) and to the descriptor (which renders the link),
 * so that the URL a tab navigates to and the URL that resolves a component cannot drift apart.
 */
export type EntityTabDescriptor = {
  /** Last URL segment of the tab's route, appended to `<entity>/<id>/`. Lower-case, no slashes. */
  segment: string;
  /** Transloco key of the tab's label. Resolved with `{ entity }`, as the generic tab labels are. */
  i18nKey: string;
  /** Leaves out the entity status bar (breadcrumb) while this tab is open — for a tab that brings a header of its own. */
  hideStatusbar?: boolean;
  /** Suffix for the link's `data-testid`; defaults to `show-<segment>`. */
  testIdSuffix?: string;
  /**
   * Routes to nest **below** the tab's own route, so the tab's component can host a `<router-outlet>` and
   * the screens inside it get URLs of their own. Only a tab that is itself a container needs this; a leaf
   * tab leaves it undefined and gets exactly the route it always did.
   *
   * Pass `[]` when the children are not known until navigation — they are read fresh from the route on
   * every recognition, so a {@link canMatch} guard may fill them in. See `appShellRoutesGuard` in
   * base-app, which builds an application's routes out of its `AppDefinition` that way.
   */
  children?: Routes;
  /**
   * Guards deciding whether the tab's route matches. Runs during recognition, before the router reads
   * {@link children}, and may be asynchronous — which is what makes the deferred-children pattern above
   * work on a deep link rather than only after a click.
   */
  canMatch?: Route['canMatch'];
} & (
  | { component: Type<unknown>; loadComponent?: never }
  | { component?: never; loadComponent: NonNullable<Route['loadComponent']> }
);

export interface BaseEntityDescriptorOptions {
  store?: unknown;
  attrDescriptors: AbstractAttrDescriptor[];
  entityName: string;
  entityTitle?: EntityTitle;
  extraFormActionsTemplate?: ExtraFormActionsTemplate;
  extraListActionsTemplate?: ExtraFormActionsTemplate;
  /** Screens beyond List and Details. See {@link EntityTabDescriptor}. */
  extraTabs?: EntityTabDescriptor[];
  /**
   * Optional override for the transloco key root of this entity and its attributes. Defaults to the
   * value derived from {@link entityName} (`"Base Entity"` → `base_entity`); set it only when the
   * registered transloco scope differs from that convention.
   */
  i18nScope?: string;
  /**
   * Name of the attribute whose value identifies the selected entity in the
   * {@link BaseEntityStatusbarComponent}. Defaults to the `isLinkToDetails` attribute
   * (see {@link componentIdentification}).
   */
  titleKey?: string;
  isAbstract?: boolean;
  /**
   * True for an entity whose screens only look: the toolbar offers neither New nor Delete and the form cannot
   * be saved. For rows the server alone writes — issued documents, say. Distinct from {@link isAbstract}, which
   * is about inheritance, and from the preview mode, which is a host's decision about definitions built at run time.
   */
  isReadOnly?: boolean;
  /** The code of the entity definition behind a metadata-defined type; set by the dynamic descriptor. */
  entityDefinitionCode?: string;
  /**
   * Code of this entity's records in the Base Entity records API. Set it for platform-backed entities,
   * whether their descriptor is defined at runtime or in TypeScript; leave it unset for other backends.
   */
  recordsTransferCode?: string;
  /**
   * False for an entity whose rows come into being some other way than the generic New — the users of an
   * organization, who are invited. The toolbar then does not offer New, while edit and delete stay as they
   * are. Defaults to true.
   */
  isCreatable?: boolean;
  /**
   * Whether one row may be changed, decided per entity. A row the server owns outright, an administrator's role
   * for instance, is shown and saved only where this answers true. The form then shows it read-only. Not a
   * kind of row: that is {@link isReadOnly}.
   */
  isEditable?: (entity: BaseEntity) => boolean;
  /** As {@link isEditable}, for the delete action on the row. */
  isDeletable?: (entity: BaseEntity) => boolean;
  /** Name of the entity this one inherits from. Unrelated to {@link componentParent}. */
  parentEntity?: string;
  route?: string;
  /**
   * Entity name(s) that may aggregate this one as a component. A component *instance* belongs to exactly
   * one parent (1:N containment) — it is created from the parent's form, edited in its own form and
   * deleted outright when removed there. A list is allowed because one component *type* can be hosted by
   * several parent types (an `App Widget` sits under `App Region`, `App Page` and `App Widget`).
   * Leave undefined for a stand-alone entity. Not to be confused with {@link parentEntity}, which is the
   * inheritance supertype.
   */
  componentParent?: string | string[];
  /**
   * True when the component's payload is carried inside its parent's payload — it has no endpoint and no
   * store of its own, and the parent's save persists it. False (the default) when the component is
   * persisted on its own and points back at its parent through a foreign-key attribute. Meaningless
   * without {@link componentParent}, and rejected without it.
   */
  isEmbedded?: boolean;
  /**
   * True when a user can pick one object of this entity as the **context object** — the aggregate whose embedded
   * components are then listed and edited without naming it again. Rejected on an embedded entity: it has no
   * object of its own to pick.
   */
  canContextObject?: boolean;
}

export class BaseEntityDescriptor {
  store: unknown;
  /**
   * Takes a retired row back, when this entity has retired rows (a shared type's deleted records). Assigned by the
   * facade that knows the repository, like {@link store}; the form offers Reinstate on a retired row only if it is set.
   */
  reinstate?: (id: string) => Observable<unknown>;
  attrDescriptors: AbstractAttrDescriptor[];
  entityName: string;
  entityTitle: EntityTitle;
  extraFormActionsTemplate?: ExtraFormActionsTemplate;
  extraListActionsTemplate?: ExtraFormActionsTemplate;
  extraTabs: EntityTabDescriptor[];
  i18nScope?: string;
  titleKey?: string;
  parentEntity: string | undefined;
  readonly isAbstract: boolean;
  readonly isReadOnly: boolean;
  /** The code of the entity definition behind a metadata-defined type; undefined for a hand-written one. */
  readonly entityDefinitionCode: string | undefined;
  /** Code used by the Base Entity records API; undefined when this descriptor's records use another backend. */
  readonly recordsTransferCode: string | undefined;
  readonly isCreatable: boolean;
  readonly isEditable: ((entity: BaseEntity) => boolean) | undefined;
  readonly isDeletable: ((entity: BaseEntity) => boolean) | undefined;
  route: string | undefined;
  /** Normalized {@link BaseEntityDescriptorOptions.componentParent}; empty when this is not a component. */
  readonly componentParents: readonly string[];
  readonly isEmbedded: boolean;
  readonly canContextObject: boolean;

  constructor({
    store,
    attrDescriptors,
    entityName,
    entityTitle,
    extraFormActionsTemplate,
    extraListActionsTemplate,
    extraTabs,
    i18nScope,
    titleKey,
    isAbstract,
    isReadOnly,
    entityDefinitionCode,
    recordsTransferCode,
    isCreatable,
    isEditable,
    isDeletable,
    parentEntity,
    route,
    componentParent,
    isEmbedded,
    canContextObject,
  }: BaseEntityDescriptorOptions) {
    this.store = store;
    this.attrDescriptors = attrDescriptors;
    this.entityName = entityName;
    this.entityTitle = entityTitle ?? '';
    this.extraFormActionsTemplate = extraFormActionsTemplate;
    this.extraListActionsTemplate = extraListActionsTemplate;
    this.extraTabs = extraTabs ?? [];
    this.i18nScope = i18nScope;
    this.titleKey = titleKey;
    this.isAbstract = isAbstract ?? false;
    this.isReadOnly = isReadOnly ?? false;
    this.entityDefinitionCode = entityDefinitionCode;
    this.recordsTransferCode = recordsTransferCode;
    this.isCreatable = isCreatable ?? true;
    this.isEditable = isEditable;
    this.isDeletable = isDeletable;
    this.parentEntity = parentEntity;
    this.route = route;
    this.componentParents = componentParent === undefined ? [] : [componentParent].flat();
    this.isEmbedded = isEmbedded ?? false;
    this.canContextObject = canContextObject ?? false;
    if (this.canContextObject && this.isEmbedded) {
      throw new Error(`'${entityName}' declares canContextObject but is embedded; only a stand-alone entity can be picked as the context object.`);
    }
    // Descriptors are built at bootstrap, so an embedded declaration without a parent fails loudly here
    // rather than producing a component that has neither an own endpoint nor a payload to travel in.
    if (this.isEmbedded && this.componentParents.length === 0) {
      throw new Error(`'${entityName}' declares isEmbedded without a componentParent; an embedded component has to name the entity whose payload carries it.`);
    }
    // Stamp the shared transloco key root onto every leaf attribute (recursing through nested flexbox descriptors).
    filterAttributeDescriptors(this.attrDescriptors).forEach((attrDescriptor) => attrDescriptor.setI18nContext(this.scopeRoot()));
  }

  public createTestId(suffix: string): string {
    return createTestId(this.entityName, suffix);
  }

  /** Transloco key root for this entity, derived from {@link entityName} unless {@link i18nScope} overrides it. */
  public scopeRoot(): string {
    return this.i18nScope ?? toI18nKey(this.entityName);
  }

  /**
   * Full transloco key for the entity name: `<scopeRoot>._self`. The reserved `_self` segment keeps the
   * entity name in the same object as its attribute labels without the two colliding.
   */
  public i18nKey(): string {
    return `${this.scopeRoot()}._self`;
  }

  /** True when this entity is a part of another one rather than a stand-alone aggregate root. */
  public isComponent(): boolean {
    return this.componentParents.length > 0;
  }

  public isComponentOf(entityName: string): boolean {
    return this.componentParents.includes(entityName);
  }

  /**
   * Attribute holding this component's reference back to its parent — the `FOREIGN_KEY` attribute whose
   * `linkedEntityType` names one of {@link componentParents}. Returns `undefined` for a stand-alone entity
   * and for an embedded component, neither of which carries such a reference: an embedded component is
   * located by its position in the parent's payload, not by a foreign key.
   */
  public parentReferenceAttrName(): string | undefined {
    if (!this.isComponent() || this.isEmbedded) return undefined;

    const attrDescriptor = filterAttributeDescriptors(this.attrDescriptors).find(
      (attrDescriptor) => attrDescriptor.formControlType === FormControlType.FOREIGN_KEY && attrDescriptor.linkedEntityType !== undefined && this.isComponentOf(attrDescriptor.linkedEntityType),
    );

    return attrDescriptor?.attrName;
  }

  componentIdentification(): string {
    const attrDescriptor = filterAttributeDescriptors(this.attrDescriptors).find((attrDescriptor) => attrDescriptor.isLinkToDetails === true);

    return attrDescriptor?.attrName ?? '';
  }

  /** The attributes that carry embedded children — one route branch, and one row list, per entry. */
  public embeddedAttrDescriptors(): BaseEntityAttrDescriptor[] {
    return filterAttributeDescriptors(this.attrDescriptors).filter((attrDescriptor) => attrDescriptor.formControlType === FormControlType.EMBEDDED_COMPONENTS);
  }

  /**
   * The attribute carrying `entityName`'s rows. An embedded child is addressed in the URL by its entity
   * name, so two attributes offering the same child type would make that segment ambiguous — hence the
   * error rather than a silent first-match.
   */
  public embeddedAttrFor(entityName: string): BaseEntityAttrDescriptor | undefined {
    const candidates = this.embeddedAttrDescriptors().filter((attrDescriptor) => attrDescriptor.linkedEntityType === entityName);
    if (candidates.length > 1) {
      const attrNames = candidates.map((attrDescriptor) => `'${attrDescriptor.attrName}'`).join(', ');
      throw new Error(`'${this.entityName}' declares ${attrNames} as embedded '${entityName}' components; an embedded child type may be carried by only one attribute, because the route segment names the entity.`);
    }

    return candidates[0];
  }

  /** Name of the attribute whose value labels the selected entity in the status bar. */
  public titleAttrName(): string {
    return this.titleKey ?? this.componentIdentification();
  }

  public overwriteLinkedEntityAttr(attrName: string, linkedEntityName: string): void {
    const attrDescriptor = filterAttributeDescriptors(this.attrDescriptors).find((attrDescriptor) => attrDescriptor.attrName === attrName);

    if (attrDescriptor) {
      attrDescriptor.linkedEntityType = linkedEntityName;
    }
  }
}
