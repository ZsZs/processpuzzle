import type { BaseEntityAttrDescriptor, BaseEntityDescriptor } from '@processpuzzle/base-entity';
import { type ControlDataContext, controlTestersFor, type FixtureOverride, identificationAttrFromTesters, isOptionalDropdown } from '../controls/control-tester';

/** Returns only attrs that represent actual form inputs. */
export function inputAttrs(descriptor: BaseEntityDescriptor): BaseEntityAttrDescriptor[] {
  return controlTestersFor(descriptor).map((tester) => tester.attr);
}

/** Returns the identification attr (isLinkToDetails === true). */
export function identificationAttr(descriptor: BaseEntityDescriptor): BaseEntityAttrDescriptor | undefined {
  return identificationAttrFromTesters(descriptor);
}

export function createControlDataContext(
  descriptor: BaseEntityDescriptor,
  descriptorMap: Map<string, BaseEntityDescriptor> = new Map(),
  createdIdsByEntity: Record<string, string> = {},
  createdDataByEntity: Record<string, Record<string, string>> = {},
  uniqueSuffix = '',
): ControlDataContext {
  return {
    descriptor,
    descriptorMap,
    createdIdsByEntity,
    createdDataByEntity,
    uniqueSuffix,
  };
}

/** Builds a valid data payload for CREATE. */
export function buildCreateData(descriptor: BaseEntityDescriptor, resolvedForeignKeys: Record<string, string> = {}, uniqueSuffix = ''): Record<string, string> {
  return buildCreateDataForContext(createControlDataContext(descriptor, new Map(), resolvedForeignKeys, {}, uniqueSuffix));
}

export function buildCreateDataForContext(context: ControlDataContext): Record<string, string> {
  const pinned = fixtureOverrideFor(context)?.create;
  const data: Record<string, string> = {};
  for (const tester of controlTestersFor(context.descriptor)) {
    // A pinned field is not generated at all: its generator may be the very thing that cannot cope — a
    // patterned text box throws when its dashed token does not satisfy the pattern.
    if (pinned && tester.attr.attrName in pinned) continue;
    if (isOptionalDropdown(tester.attr)) continue;
    data[tester.attr.attrName] = tester.createValue(context);
  }
  return { ...data, ...pinned };
}

function fixtureOverrideFor(context: ControlDataContext): FixtureOverride | undefined {
  return context.fixtureOverrides?.find((override) => override.entityName === context.descriptor.entityName);
}

/**
 * For each linked-entity attr (FOREIGN_KEY, LOOKUP) on `descriptor`, returns the linked entity's
 * identification value, i.e. the text the autocomplete or readonly input displays.
 */
export function buildLinkedIdentifications(
  descriptor: BaseEntityDescriptor,
  descriptorMap: Map<string, BaseEntityDescriptor>,
  createdData: Record<string, Record<string, string>>,
): Record<string, string> {
  const createdIdsByEntity = Object.fromEntries(Object.keys(createdData).map((entityName) => [entityName, '']));
  return buildLinkedIdentificationsForContext({
    descriptor,
    descriptorMap,
    createdDataByEntity: createdData,
    createdIdsByEntity,
  });
}

export function buildLinkedIdentificationsForContext(context: ControlDataContext): Record<string, string> {
  const result: Record<string, string> = {};
  for (const tester of controlTestersFor(context.descriptor)) {
    if (!tester.isLinked) continue;
    const value = tester.createValue(context);
    result[tester.attr.attrName] = tester.displayValue(context, value);
  }
  return result;
}

/**
 * The entity's own identity, which an update can never carry: `BaseEntity.id` is `readonly`, and the URL a
 * detail form saves to already names it. Most entities never put it on a form at all, but one with a natural
 * key does — `App Definition` asks the designer for `claims-app` on create — and there a PUT is answered 200
 * with the id unchanged, so an update that renamed it would fail on the read-back rather than on the write.
 */
const IDENTITY_ATTR_NAME = 'id';

/** Builds an updated payload. */
export function buildUpdateData(descriptor: BaseEntityDescriptor, original: Record<string, string>): Record<string, string> {
  return buildUpdateDataForContext(createControlDataContext(descriptor), original);
}

export function buildUpdateDataForContext(context: ControlDataContext, original: Record<string, string>): Record<string, string> {
  const pinned = fixtureOverrideFor(context)?.update;
  const updated = { ...original };
  for (const tester of controlTestersFor(context.descriptor)) {
    if (tester.attr.isLinkToDetails) continue;
    if (tester.attr.attrName === IDENTITY_ATTR_NAME) continue;
    if (pinned && tester.attr.attrName in pinned) continue;
    if (isOptionalDropdown(tester.attr) && !original[tester.attr.attrName]) continue;
    updated[tester.attr.attrName] = tester.updateValue(context, original);
  }
  return { ...updated, ...pinned };
}

export { linkedFixtureAttrKey } from '../controls/control-tester';
