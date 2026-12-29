import type { BaseEntity } from '../base-entity/base-entity';
import type { DateFormat, DateStyle, TimeStyle } from '../base-entity/date-format';
import type { Multiplicity } from '../base-entity/multiplicity';
import type { ReleaseState } from '@processpuzzle/util';
import type { MapProvider } from '../base-form/address/address-map';

/**
 * The knowledge layer of `base-entity-api.yaml` as the frontend reads it: what an entity *type* is,
 * declared as data rather than as a TypeScript class with a `BaseEntityFacade` beside it.
 *
 * The model is read by two surfaces and it is deliberately one model for both. At **run time** a
 * definition arrives as JSON and is turned into a `BaseEntityDescriptor` by
 * `dynamic-entity.descriptor.ts`, so the descriptor is the thing the framework already knows how to
 * render. In the **designer** the very same rows are the entity being edited — see
 * `base-entity-authoring/` — which is what keeps the modelling tool and the runtime from drifting apart.
 *
 * Classes rather than interfaces, and only because of that second surface: `BaseEntityStore.createEntity()`
 * mints the blank row an `Add` opens a form on, and that needs a constructor. They stay plain data — a
 * definition read by `EntityDefinitionService` is the parsed JSON, never an instance of these classes, so
 * nothing may rely on `instanceof` or on a method.
 *
 * Field names mirror the contract exactly. Where the contract and the frontend disagree — its
 * `formControlType` enum is a superset of `FormControlType`, its `code`s are what the descriptor calls
 * entity *names* — the translation is the descriptor factory's job and is documented there.
 */

/**
 * `EntityDefinitionStatus` of the contract: the definition's lifecycle, as its designer decides it. Whether it is
 * live is its {@link ReleaseState}. `DRAFT` is retired — the backend stores it as `ACTIVE` — and is kept in the type
 * only for what an older backend may still answer.
 */
export type EntityDefinitionStatus = 'DRAFT' | 'ACTIVE' | 'DEPRECATED';

/** `EntitySharing` of the contract: the policy of a type a common shares with the organizations of its starter. */
export interface EntitySharing {
  write: 'COMMON_ADMIN' | 'OWNER_ORG' | 'SELF';
  visibility: 'PUBLIC' | 'OWNER_ONLY';
  /** Limits a PUBLIC type: non-owners see a record only in these states of its state machine. */
  visibleWhen?: { state: string[] };
  /** The REFERENCE attribute whose record this type's records follow: owner and visibility are that record's. */
  from?: string;
}

/** `ValueKind` of the contract: what the attribute's value *is*, as opposed to how it is edited. */
export type EntityValueKind = 'TEXT' | 'NUMBER' | 'BOOLEAN' | 'DATE' | 'DATE_TIME' | 'ENUM' | 'REFERENCE';

/**
 * The three enums of the contract, as the authoring form's dropdown options.
 *
 * Spelled out next to the types they enumerate rather than derived from anything: a TypeScript union has
 * no run-time representation, so the list and the type have to be written twice — declaring them side by
 * side is what makes a divergence visible in one diff.
 *
 * {@link ENTITY_FORM_CONTROL_TYPES} is the **contract's** `FormControlType`, which is what the backend
 * validates a definition against — not the `FormControlType` of `abstact-attr.descriptor.ts`, whose extra
 * members (`ADDITIONAL_PROPERTIES`, `FLEX_BOX`, `LABEL`, `TAGS`, `TITLE`) are rendering concerns a
 * definition cannot name. `CONTROL_TYPES` in `dynamic-entity.descriptor.ts` maps one onto the other.
 */
export const ENTITY_DEFINITION_STATUSES: readonly EntityDefinitionStatus[] = ['ACTIVE', 'DEPRECATED'];
export const ENTITY_VALUE_KINDS: readonly EntityValueKind[] = ['TEXT', 'NUMBER', 'BOOLEAN', 'DATE', 'DATE_TIME', 'ENUM', 'REFERENCE'];
export const ENTITY_FORM_CONTROL_TYPES: readonly string[] = [
  'TEXT',
  'TEXTAREA',
  'TEXT_BOX',
  'NUMBER',
  'DATE',
  'DATE_TIME',
  'BOOLEAN',
  'CHECKBOX',
  'RADIO',
  'DROPDOWN',
  'ENUM_SELECT',
  'FOREIGN_KEY',
  'LOOKUP',
  'EMBEDDED_COMPONENTS',
  'COMPONENTS',
  'RELATED_ENTITIES',
  'ARTIFACT',
  'AVATAR',
  'STATIC_IMAGE',
  'COMMENTS',
  'ADDRESS',
  'GEO_LOCATION',
  'LINK',
  'QUANTITY',
  'MONEY',
  'DIMENSIONS',
  'CALCULATED',
  'TRACKING',
];

/**
 * One attribute of a definition — the contract's `BaseEntityAttribute`.
 *
 * `formControlType` is a plain string rather than the frontend's `FormControlType` enum: the contract
 * declares control types the frontend has no component for (`TEXT`, `NUMBER`, `ENUM_SELECT`, …), and
 * narrowing here would push the mapping into a cast at the parse boundary, where there is nothing
 * sensible to do about a value that does not fit.
 */
export class EntityAttributeDefinition implements BaseEntity {
  /**
   * Declared, never assigned. The contract does give an attribute a read-only `id`, but nothing addresses
   * one by it: `code` is unique within the definition, it is the path segment of
   * `PUT .../attributes/{attributeCode}`, and it is what `ENTITY_ATTRIBUTE_ID_FIELD` points the embedded
   * list at. `BaseEntity`'s only property is an optional `id` and TypeScript's weak-type rule rejects a
   * type sharing no property with it, so the field is declared to satisfy that — `declare` emits nothing,
   * and the payload stays exactly the shape `BaseEntityAttributeInput` describes.
   */
  declare readonly id?: string;

  code: string;
  name?: string;
  /**
   * Not part of the contract's `BaseEntityAttributeInput`, and therefore not authorable: the attribute
   * form offers no control for it, because a value typed into one would be dropped by the next save. Kept
   * on the model so that a backend which gains the field round-trips it untouched.
   */
  description?: string;
  displayOrder?: number;
  valueKind?: EntityValueKind;
  formControlType: string;
  /** How many values the attribute holds; absent means a single value — the descriptor's `multiplicity`. */
  multiplicity?: Multiplicity;
  /** Upper bound of the `x` multiplicities (`0..x`, `1..x`). */
  maxOccurs?: number;
  required?: boolean;
  indexed?: boolean;
  defaultValue?: unknown;
  /** Only meaningful for `valueKind: ENUM`; becomes the dropdown's options. */
  enumValues?: string[];
  /** Only meaningful for `valueKind: DATE / DATE_TIME`: the named style the value is shown and edited in. */
  dateFormat?: DateFormat;
  /**
   * The authoring form's flat view of {@link dateFormat}: the form builder binds one control per attribute
   * name and cannot reach into a nested object. The authoring mapper folds the two back on save.
   */
  dateStyle?: DateStyle;
  timeStyle?: TimeStyle;
  /**
   * **Code** of the definition this attribute points at — a child carried inline
   * (`EMBEDDED_COMPONENTS`) or a parent referenced by key (`FOREIGN_KEY`). The descriptor's
   * `linkedEntityType` holds the entity *name* of the same definition.
   */
  linkedEntityType?: string;
  /** The label a foreign-key control shows instead of the linked type's name; undefined keeps the name. */
  linkedEntityLabel?: string;
  /** For a DROPDOWN: the key of the suggestion source whose values it offers; undefined keeps the static list. */
  suggestionSource?: string;
  /** Code of a DATE attribute of this type whose value is the day a picked record must be valid on — see the contract. */
  asOfAttribute?: string;
  /** Marks the attribute that titles an instance — the descriptor's `isLinkToDetails`. */
  isLinkToDetails?: boolean;
  /** Whether generated entity tables omit this attribute — the descriptor's `hideInTable`. */
  hideInTable?: boolean;
  /** The list column hugs its content instead of filling the remaining width — the descriptor's `autosizeColumn`. */
  autosizeColumn?: boolean;
  /** Predefined avatar icon or image URL fallback for AVATAR form control. */
  defaultAvatar?: string;
  /** `ADDRESS` only: show the address on a map — the descriptor's `showMap`. */
  showMap?: boolean;
  /** `ADDRESS` only: who draws the map; OpenStreetMap when absent. */
  mapProvider?: MapProvider;
  /** `ADDRESS` only: the ISO 3166-1 alpha-2 code a new address starts with. */
  defaultCountry?: string;
  /** `QUANTITY` only: the quantity kind whose units are offered — the descriptor's `quantityKind`. */
  quantityKind?: string;
  /** `QUANTITY` and `DIMENSIONS`: the unit codes offered; the whole kind when empty. */
  allowedUnits?: string[];
  /** `QUANTITY` and `DIMENSIONS`: the unit a new value starts in. */
  defaultUnit?: string;
  /** `QUANTITY` and `DIMENSIONS`: the most decimal places an amount may have. */
  scale?: number;
  /** `MONEY` only: the ISO 4217 codes offered; every currency when empty. */
  allowedCurrencies?: string[];
  /** `MONEY` only: the currency a new amount starts in. */
  defaultCurrency?: string;
  /** `DIMENSIONS` only: 2 or 3 axes. */
  dimensionCount?: 2 | 3;

  constructor(init: Partial<EntityAttributeDefinition> = {}) {
    this.code = init.code ?? '';
    this.name = init.name;
    this.description = init.description;
    this.displayOrder = init.displayOrder;
    this.valueKind = init.valueKind;
    // The contract requires it and the form marks it required too, but a blank row has to exist before it
    // can be filled in — hence a default rather than a throw.
    this.formControlType = init.formControlType ?? 'TEXT_BOX';
    this.multiplicity = init.multiplicity;
    this.maxOccurs = init.maxOccurs;
    this.required = init.required;
    this.indexed = init.indexed;
    this.defaultValue = init.defaultValue;
    this.enumValues = init.enumValues;
    this.dateFormat = init.dateFormat;
    this.dateStyle = init.dateStyle;
    this.timeStyle = init.timeStyle;
    this.linkedEntityType = init.linkedEntityType;
    this.linkedEntityLabel = init.linkedEntityLabel;
    this.suggestionSource = init.suggestionSource;
    this.asOfAttribute = init.asOfAttribute;
    this.isLinkToDetails = init.isLinkToDetails;
    this.hideInTable = init.hideInTable;
    this.autosizeColumn = init.autosizeColumn;
    this.defaultAvatar = init.defaultAvatar;
    this.showMap = init.showMap;
    this.mapProvider = init.mapProvider;
    this.defaultCountry = init.defaultCountry;
    this.quantityKind = init.quantityKind;
    this.allowedUnits = init.allowedUnits;
    this.defaultUnit = init.defaultUnit;
    this.scale = init.scale;
    this.allowedCurrencies = init.allowedCurrencies;
    this.defaultCurrency = init.defaultCurrency;
    this.dimensionCount = init.dimensionCount;
  }
}

/**
 * An entity type — the contract's `BaseEntityDefinition`.
 *
 * {@link id} is a **mirror of {@link code}** rather than an independent field, maintained by
 * `EntityDefinitionMapper`. The contract addresses a definition by `code`
 * (`/entity-definitions/{code}`) while the generated screens address a record by `id`: every
 * single-record URL `BaseEntityRestService` builds comes from `id`, and so does the details link
 * `BaseFormNavigatorSingletonStore` renders. Mirroring the two in the mapper is what lets the stock
 * screens author definitions unchanged — the same arrangement `StateMachineDefinition` uses for its
 * `entityName`. The read-only uuid the contract also calls `id` is not carried: nothing addresses a
 * definition by it, and `BaseEntityDefinitionInput` has no field to send it back in.
 */
export class EntityDefinition implements BaseEntity {
  /** Mirror of {@link code}; maintained by the mapper and never edited. See the class comment. */
  id?: string;
  code: string;
  name: string;
  description?: string;
  status?: EntityDefinitionStatus;
  /** Where this draft stands against the release; reported by the backend, never sent back. */
  releaseState?: ReleaseState;
  /** **Codes** of the definitions that may aggregate this one; empty for a stand-alone entity. */
  componentParents?: string[];
  /** True when this definition's payload travels inside its parent's and it has no rows of its own. */
  isEmbedded?: boolean;
  /** True when a user can pick one object of this type as the context object; see `BaseEntityDescriptorOptions.canContextObject`. */
  canContextObject?: boolean;
  /** Set on a type of a common: shared with every organization of its starter. Kept as read so a save does not drop it. */
  sharing?: EntitySharing;
  /** Natural keys: attribute codes whose values together are unique among the type's non-retired records. Kept as read. */
  identifiers?: string[][];
  /**
   * Form layout: each row lists the attribute codes shown side by side, rows top to bottom. An attribute no row
   * names follows in a row of its own, in `displayOrder`. Absent: one attribute per row, as before.
   */
  layout?: string[][];
  /**
   * The `layout` as the designer edits it: one row per line, the attribute codes of a row separated by commas.
   * Form-only; the mapper derives it from `layout` and turns it back into `layout` on save.
   */
  layoutText?: string;
  /**
   * Set on a type this organization reads but does not own: the key of the common that shares it. Such a type is
   * released, shown read-only, and neither changed nor deleted from here. Reported by the backend, never sent back.
   */
  sharedFrom?: string;
  attributes?: EntityAttributeDefinition[];
  // region server-assigned
  version?: number;
  createdAt?: string;
  updatedAt?: string;
  // endregion

  constructor(init: Partial<EntityDefinition> = {}) {
    this.code = init.code ?? '';
    this.id = init.id ?? this.code;
    this.name = init.name ?? '';
    this.description = init.description;
    this.status = init.status;
    this.releaseState = init.releaseState;
    // Empty arrays rather than undefined, so the TAGS control and the embedded list always have something
    // to append to.
    this.componentParents = init.componentParents ?? [];
    this.isEmbedded = init.isEmbedded ?? false;
    this.canContextObject = init.canContextObject ?? false;
    this.sharing = init.sharing;
    this.identifiers = init.identifiers;
    this.layout = init.layout;
    this.layoutText = init.layoutText;
    this.sharedFrom = init.sharedFrom;
    this.attributes = init.attributes ?? [];
    this.version = init.version;
    this.createdAt = init.createdAt;
    this.updatedAt = init.updatedAt;
  }
}

/**
 * An instance of a metadata-defined entity, as the framework's components see it: **flat**.
 *
 * The contract keeps the attribute values in a nested `payload` (`EntityObject`), which no generated
 * form or table could bind to — `BaseEntityFormBuilder` addresses a control by `attrName` on the entity
 * itself, and `BaseEntityListComponent` reads a cell the same way. `DynamicEntityMapper` flattens on the
 * way in and re-nests on the way out, so this shape is what the whole frontend works with and the
 * envelope never leaks past the repository.
 *
 * `version` rides along because the update endpoint requires it for optimistic locking; it is a property
 * of the row, not of the entity's metadata, which is why no attribute descriptor ever names it.
 */
export interface DynamicEntity {
  id?: string;
  version?: number;
  /** When the record of a shared type was retired — it still resolves, but lists leave it out. */
  retiredAt?: string;
  /** Whether the current organization may change or retire this row; reported by the backend, never sent back. */
  canWrite?: boolean;
  [attrName: string]: unknown;
}

/** The `content` page every list endpoint of the contract answers with. */
export interface EntityDefinitionPage {
  content?: EntityDefinition[];
}

/**
 * A deprecated definition is not rendered. Which definitions the running application has at all is the release's
 * business: it reads the released rows. (`DRAFT` is not rendered either, for an older backend that still answers it.)
 */
export function isRenderable(definition: EntityDefinition): boolean {
  return definition.status === undefined || definition.status === 'ACTIVE';
}
