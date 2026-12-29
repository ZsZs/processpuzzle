import { FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { AbstractAttrDescriptor } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { FlexboxDescriptor, FlexDirection } from '../base-entity/flexboxDescriptor';
import { effectiveDateFormat } from '../base-entity/date-format';
import { toSelectables } from '../base-entity/selectables';
import { DynamicEntity, EntityAttributeDefinition, EntityDefinition } from './entity-definition';

/**
 * Resolves a definition by its `code` — how an attribute names an embedded child or a foreign-key target.
 * Supplied by the caller rather than injected, so this module stays a pure function of its inputs.
 */
export type DefinitionLookup = (code: string) => EntityDefinition | undefined;

/**
 * The contract's `FormControlType` is a **superset** of the frontend's: it names value-shaped kinds
 * (`TEXT`, `NUMBER`, `BOOLEAN`, `DATE_TIME`, `ENUM_SELECT`) that the frontend expresses through the
 * control it renders them with. This table is that translation and nothing else — every value on the
 * right is a key of `FORM_CONTROL_COMPONENTS` in `base-entity-form.builder.ts`, which is what makes an
 * unmapped one a runtime throw rather than a blank field.
 *
 * The pairs worth justifying:
 * - `NUMBER` also sets `inputType: 'number'` (see {@link optionsOf}) — a textbox is the right control,
 *   the keyboard and the spinner are what differ.
 * - `DATE_TIME` maps to `DATE`: `DatepickerComponent` is the only temporal control there is. What makes it
 *   edit a time of day too is the descriptor's `dateFormat`, which {@link attrDescriptorOf} resolves with the
 *   DATE_TIME defaults — so its `timeStyle` is `short` unless the definition says otherwise.
 * - `BOOLEAN` and `CHECKBOX` both map to `CHECKBOX` — the contract distinguishes the value kind from the
 *   widget, the frontend has one widget for it.
 * - `ENUM_SELECT` and `DROPDOWN` both map to `DROPDOWN`, fed by `enumValues`.
 */
const CONTROL_TYPES: Readonly<Record<string, FormControlType>> = {
  ADDITIONAL_PROPERTIES: FormControlType.ADDITIONAL_PROPERTIES,
  ADDRESS: FormControlType.ADDRESS,
  ARTIFACT: FormControlType.ARTIFACT,
  AVATAR: FormControlType.AVATAR,
  STATIC_IMAGE: FormControlType.STATIC_IMAGE,
  BOOLEAN: FormControlType.CHECKBOX,
  CALCULATED: FormControlType.CALCULATED,
  CHECKBOX: FormControlType.CHECKBOX,
  CREATION_TIME: FormControlType.CREATION_TIME,
  COMMENTS: FormControlType.COMMENTS,
  COMPONENTS: FormControlType.COMPONENTS,
  DATE: FormControlType.DATE,
  DATE_TIME: FormControlType.DATE,
  DIMENSIONS: FormControlType.DIMENSIONS,
  DROPDOWN: FormControlType.DROPDOWN,
  EMBEDDED_COMPONENTS: FormControlType.EMBEDDED_COMPONENTS,
  EMBEDDED_LIST: FormControlType.EMBEDDED_LIST,
  EMBEDDED_OBJECT: FormControlType.EMBEDDED_OBJECT,
  ENUM_SELECT: FormControlType.DROPDOWN,
  FLEX_BOX: FormControlType.FLEX_BOX,
  FOREIGN_KEY: FormControlType.FOREIGN_KEY,
  GEO_LOCATION: FormControlType.GEO_LOCATION,
  LABEL: FormControlType.LABEL,
  LINK: FormControlType.LINK,
  LOOKUP: FormControlType.LOOKUP,
  MONEY: FormControlType.MONEY,
  NUMBER: FormControlType.TEXT_BOX,
  QUANTITY: FormControlType.QUANTITY,
  RADIO: FormControlType.RADIO,
  RELATED_ENTITIES: FormControlType.RELATED_ENTITIES,
  TAGS: FormControlType.TAGS,
  TRACKING: FormControlType.TRACKING,
  TEXT: FormControlType.TEXT_BOX,
  TEXTAREA: FormControlType.TEXTAREA,
  TEXT_BOX: FormControlType.TEXT_BOX,
  TITLE: FormControlType.TITLE,
};

/**
 * A control type the frontend can render.
 *
 * An unrecognized value falls back to `TEXT_BOX` rather than throwing. A definition may name a control the
 * running frontend has not caught up to — the same situation an `AppDefinition` naming an unknown route
 * kind is in, and treated the same way: degrade at the one field concerned instead of taking a screen
 * down. A text box shows the value and lets it be edited, which is the least wrong thing to do with an
 * attribute nobody has a widget for.
 */
export function controlTypeOf(attribute: EntityAttributeDefinition): FormControlType {
  return CONTROL_TYPES[attribute.formControlType] ?? FormControlType.TEXT_BOX;
}

/**
 * Turns one entity definition into the descriptor the generated screens render from.
 *
 * The result is an ordinary {@link BaseEntityDescriptor} — the same object a hand-written
 * `createDescriptor()` returns — which is the whole point: nothing downstream of here can tell a
 * metadata-defined entity from a compiled one. `store` is left unset; the facade binds it (see
 * `BaseEntityFacade.descriptor`).
 *
 * Three translations happen here, all of them from the contract's vocabulary to the descriptor's:
 * - **code → name.** `componentParents` and every `linkedEntityType` name a definition by `code`, while
 *   the descriptor's equivalents name an entity by `entityName`. A code with no definition behind it is
 *   dropped rather than passed through: `embeddedAttrFor()` and `isComponentOf()` compare against names,
 *   so a stray code would silently match nothing anyway, and dropping it keeps a broken reference from
 *   also breaking `isEmbedded`'s "must name a parent" invariant.
 * - **`enumValues` → `selectables`.** Through `toSelectables`, so the options are keyed exactly as a
 *   hand-written descriptor's are.
 * - **child `isLinkToDetails` → `referenceIdField`.** Text titles remain their own key; a foreign-key title uses
 *   the embedded row's stable id, with the foreign key retained as a fallback for older rows. See {@link referenceIdFieldOf}.
 *
 * Attributes are ordered by `displayOrder`, which is the authored field order and therefore the form's
 * and the table's column order. Ties keep the order the backend sent, so a definition that sets no
 * `displayOrder` at all still renders in its declared order.
 */
export function descriptorOf(definition: EntityDefinition, lookup: DefinitionLookup): BaseEntityDescriptor {
  const attributes = [...(definition.attributes ?? [])].sort(byDisplayOrder);
  const componentParents = namesOf(definition.componentParents, lookup);
  const ownerWrites = !!definition.sharedFrom && sharingWriteOf(definition, lookup) === 'OWNER_ORG';

  return new BaseEntityDescriptor({
    entityName: definition.name,
    // `entityTitle` is deliberately **not** set. It is an override of the status bar's crumb text, and a
    // non-empty one wins over the row's own identifying value — so setting it to the definition's name made
    // every crumb read `Order` instead of `ORD-1001`, at every level, which is the one thing the status bar
    // exists to tell the user. Left unset, `titleAttrName()` falls through to the `isLinkToDetails`
    // attribute, exactly as it does for a hand-written descriptor: none of those sets `entityTitle` either.
    attrDescriptors: layoutOf(definition.layout, attributes.map((attribute) => attrDescriptorOf(attribute, lookup))),
    componentParent: componentParents,
    // `isEmbedded` is dropped when no parent name resolved, because the descriptor's constructor throws on
    // that combination — rightly, since such a component has neither an endpoint of its own nor a payload
    // to travel in. A definition in that state is malformed (or names a parent this tenant has deleted),
    // and it is worth more to render its attributes read-through than to fail the whole route with an
    // exception thrown while the router is building children.
    isEmbedded: definition.isEmbedded === true && componentParents.length > 0,
    canContextObject: definition.canContextObject === true,
    // A common's owner-written type is writable by its owning organization; other shared types are read-only here.
    isReadOnly: !!definition.sharedFrom && !ownerWrites,
    entityDefinitionCode: definition.code,
    recordsTransferCode: definition.code,
    // A retired record of a shared type is shown, not changed: it comes back through Reinstate.
    // Undefined while the row is still loading, as for the definition descriptor.
    isEditable: (entity) => {
      const dynamicEntity = entity as DynamicEntity | undefined;
      return !dynamicEntity?.retiredAt && (!ownerWrites || dynamicEntity?.canWrite === true);
    },
    isDeletable: (entity) => {
      const dynamicEntity = entity as DynamicEntity | undefined;
      return !dynamicEntity?.retiredAt && (!ownerWrites || dynamicEntity?.canWrite === true);
    },
  });
}

/**
 * Arranges the attribute descriptors in the rows of the definition's `layout`: one column of rows, each row a
 * flexbox. A code that names no attribute, or one a row already placed, is skipped; an attribute no row names
 * follows in a row of its own, in the order it came. Without a layout the descriptors stay a flat list.
 */
function layoutOf(layout: string[][] | undefined, descriptors: BaseEntityAttrDescriptor[]): AbstractAttrDescriptor[] {
  if (!layout?.length) return descriptors;
  const byCode = new Map(descriptors.map((descriptor) => [descriptor.attrName, descriptor]));
  const placed = new Set<string>();
  const rows: BaseEntityAttrDescriptor[][] = [];
  for (const codes of layout) {
    const row = codes.filter((code) => byCode.has(code) && !placed.has(code));
    row.forEach((code) => placed.add(code));
    if (row.length) rows.push(row.map((code) => byCode.get(code) as BaseEntityAttrDescriptor));
  }
  descriptors.filter((descriptor) => !placed.has(descriptor.attrName)).forEach((descriptor) => rows.push([descriptor]));
  const column = new FlexboxDescriptor(
    rows.map((row) => {
      const flexRow = new FlexboxDescriptor(row, FlexDirection.ROW);
      flexRow.style = { 'column-gap': '16px' };
      return flexRow;
    }),
    FlexDirection.COLUMN,
  );
  return [column];
}

/** One attribute as an `BaseEntityAttrDescriptor`, with everything the definition has to say about it. */
function attrDescriptorOf(attribute: EntityAttributeDefinition, lookup: DefinitionLookup): BaseEntityAttrDescriptor {
  const attrDescriptor = new BaseEntityAttrDescriptor(
    attribute.code,
    controlTypeOf(attribute),
    // The authored `name` is the label, falling back to the code. It is also the *fallback* for the
    // transloco key the descriptor derives (`<entity>.<attr>`), so a tenant that seeds a bundle gets a
    // translated label and one that does not gets the authored one — never a bare attribute code.
    attribute.name ?? attribute.code,
    attribute.enumValues?.length ? toSelectables(attribute.enumValues) : undefined,
    attribute.isLinkToDetails === true,
    optionsOf(attribute),
  );

  attrDescriptor.required = attribute.required === true;
  attrDescriptor.autosizeColumn = attribute.autosizeColumn === true;
  attrDescriptor.hideInTable = attribute.hideInTable === true;
  attrDescriptor.multiplicity = attribute.multiplicity;
  attrDescriptor.maxOccurs = attribute.maxOccurs;
  attrDescriptor.description = attribute.description;
  if (attribute.defaultAvatar) attrDescriptor.defaultAvatar = attribute.defaultAvatar;
  if (attrDescriptor.formControlType === FormControlType.ADDRESS) {
    attrDescriptor.showMap = attribute.showMap === true;
    if (attribute.mapProvider) attrDescriptor.mapProvider = attribute.mapProvider;
    if (attribute.defaultCountry) attrDescriptor.defaultCountry = attribute.defaultCountry;
  }
  applyMeasureOptions(attrDescriptor, attribute);
  // Resolved here because this is the last place that knows the value kind: the descriptor carries none,
  // and a DATE_TIME attribute without a format of its own must still get a time field.
  if (attribute.valueKind === 'DATE' || attribute.valueKind === 'DATE_TIME') attrDescriptor.dateFormat = effectiveDateFormat(attribute, attribute.valueKind);

  const linkedEntityName = attribute.linkedEntityType ? lookup(attribute.linkedEntityType)?.name : undefined;
  if (linkedEntityName) attrDescriptor.linkedEntityType = linkedEntityName;
  if (attribute.linkedEntityLabel) attrDescriptor.linkedEntityLabel = attribute.linkedEntityLabel;
  // A DROPDOWN's suggestion source is the descriptor's tagSuggestions, the key the form's source registry is searched by.
  if (attribute.suggestionSource) attrDescriptor.tagSuggestions = attribute.suggestionSource;
  if (attribute.asOfAttribute) attrDescriptor.asOfAttribute = attribute.asOfAttribute;

  if (attrDescriptor.formControlType === FormControlType.EMBEDDED_COMPONENTS) {
    attrDescriptor.referenceIdField = referenceIdFieldOf(attribute, lookup);
    attrDescriptor.referenceIdFieldFallback = referenceIdFieldFallbackOf(attribute, lookup);
    // A to-many list of sub-forms is not a table cell. Every hand-written descriptor in this workspace
    // hides its embedded lists from the table for the same reason.
    attrDescriptor.hideInTable = true;
  }

  return attrDescriptor;
}

/**
 * The options of a `QUANTITY`, `MONEY` or `DIMENSIONS` attribute. Each is copied only where the control uses it,
 * so a definition that carries a leftover `scale` on a text box does not give the text box one.
 */
function applyMeasureOptions(descriptor: BaseEntityAttrDescriptor, attribute: EntityAttributeDefinition): void {
  switch (descriptor.formControlType) {
    case FormControlType.QUANTITY:
      if (attribute.quantityKind) descriptor.quantityKind = attribute.quantityKind;
      applyUnitOptions(descriptor, attribute);
      break;
    case FormControlType.DIMENSIONS:
      applyUnitOptions(descriptor, attribute);
      descriptor.dimensionCount = attribute.dimensionCount === 3 ? 3 : 2;
      break;
    case FormControlType.MONEY:
      if (attribute.allowedCurrencies?.length) descriptor.allowedCurrencies = attribute.allowedCurrencies;
      if (attribute.defaultCurrency) descriptor.defaultCurrency = attribute.defaultCurrency;
      break;
    default:
      break;
  }
}

/** What `QUANTITY` and `DIMENSIONS` share: the units on offer, the one to start in and the decimal places. */
function applyUnitOptions(descriptor: BaseEntityAttrDescriptor, attribute: EntityAttributeDefinition): void {
  if (attribute.allowedUnits?.length) descriptor.allowedUnits = attribute.allowedUnits;
  if (attribute.defaultUnit) descriptor.defaultUnit = attribute.defaultUnit;
  if (attribute.scale !== undefined && attribute.scale !== null) descriptor.scale = attribute.scale;
}

/**
 * What identifies one embedded row in a URL segment.
 *
 * Scalar identifying fields remain the row key for existing definitions that do not carry ids. A foreign-key
 * title is different: its value can repeat among sibling rows, so it gets a generated stable id and the FK is
 * retained separately as a legacy-key fallback. Non-embedded children keep the default `id` key.
 */
export function referenceIdFieldOf(attribute: EntityAttributeDefinition, lookup: DefinitionLookup): string {
  const child = attribute.linkedEntityType ? lookup(attribute.linkedEntityType) : undefined;
  const attributes = [...(child?.attributes ?? [])].sort(byDisplayOrder);
  const titleAttribute = attributes.find((candidate) => candidate.isLinkToDetails === true);

  if (child?.isEmbedded === true && titleAttribute?.formControlType === 'FOREIGN_KEY') return 'id';

  return titleAttribute?.code ?? (child?.isEmbedded === true ? attributes[0]?.code : undefined) ?? 'id';
}

/** A foreign-key title is readable but not unique among embedded rows; retain it only to open legacy rows. */
export function referenceIdFieldFallbackOf(attribute: EntityAttributeDefinition, lookup: DefinitionLookup): string | undefined {
  const child = attribute.linkedEntityType ? lookup(attribute.linkedEntityType) : undefined;
  const titleAttribute = [...(child?.attributes ?? [])].sort(byDisplayOrder).find((candidate) => candidate.isLinkToDetails === true);

  return child?.isEmbedded === true && titleAttribute?.formControlType === 'FOREIGN_KEY' ? titleAttribute.code : undefined;
}

/**
 * The `options` bag `BaseEntityAttrDescriptor` passes to its control. Only the input type is decided from
 * metadata today, and only for `NUMBER` — `TextboxComponent` binds it to `<input [type]>`, so this is
 * what makes a numeric attribute get a numeric keyboard and spinner instead of a plain text field.
 */
function optionsOf(attribute: EntityAttributeDefinition): { inputType: 'text' | 'number' } | undefined {
  return attribute.formControlType === 'NUMBER' || attribute.valueKind === 'NUMBER' ? { inputType: 'number' } : undefined;
}

/**
 * The sharing write policy that governs a definition. An embedded component carries none of its own — it lives in its
 * parent's record — so it takes the policy of the first parent that declares one, walking up the parents. The walk
 * stops at a code it has seen, so a malformed cycle of parents cannot loop.
 */
function sharingWriteOf(definition: EntityDefinition, lookup: DefinitionLookup, seen: Set<string> = new Set()): string | undefined {
  if (definition.sharing?.write) return definition.sharing.write;
  if (!definition.isEmbedded || seen.has(definition.code)) return undefined;
  seen.add(definition.code);
  for (const parentCode of definition.componentParents ?? []) {
    const parent = lookup(parentCode);
    const write = parent ? sharingWriteOf(parent, lookup, seen) : undefined;
    if (write) return write;
  }
  return undefined;
}

/** Definition codes as entity names, dropping any code no definition answers to. */
function namesOf(codes: string[] | undefined, lookup: DefinitionLookup): string[] {
  return (codes ?? []).map((code) => lookup(code)?.name).filter((name): name is string => !!name);
}

/** Ascending `displayOrder`; an attribute that declares none sorts after the ones that do, in arrival order. */
function byDisplayOrder(left: EntityAttributeDefinition, right: EntityAttributeDefinition): number {
  return (left.displayOrder ?? Number.MAX_SAFE_INTEGER) - (right.displayOrder ?? Number.MAX_SAFE_INTEGER);
}
