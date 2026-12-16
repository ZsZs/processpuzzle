import { describe, expect, it } from 'vitest';
import type { BaseEntityAttrDescriptor, BaseEntityDescriptor } from '@processpuzzle/base-entity';
import type { FixtureOverride } from '../controls/control-tester';
import { buildCreateDataForContext, buildUpdateDataForContext } from './test-data-factory';

/** Plain objects, as the suites receive descriptors off the registry JSON — see control-tester.spec.ts. */
function descriptor(entityName: string, extraAttrs: Array<Record<string, unknown>> = []): BaseEntityDescriptor {
  const attrs = [
    { attrName: 'name', formControlType: 'TEXT_BOX', label: 'Name' },
    { attrName: 'valueKind', formControlType: 'DROPDOWN', required: true, selectables: [{ value: 'TEXT' }, { value: 'NUMBER' }, { value: 'DATE_TIME' }] },
    ...extraAttrs,
  ] as unknown as BaseEntityAttrDescriptor[];
  return { entityName, attrDescriptors: attrs } as unknown as BaseEntityDescriptor;
}

const overrides: FixtureOverride[] = [{ entityName: 'Attribute', create: { valueKind: 'DATE_TIME' }, update: { valueKind: 'DATE_TIME' }, reason: 'test' }];

describe('fixtureOverrides', () => {
  it('replaces the generated value of a pinned field and keeps the others generated', () => {
    const generated = buildCreateDataForContext({ descriptor: descriptor('Attribute'), descriptorMap: new Map() });
    const pinned = buildCreateDataForContext({ descriptor: descriptor('Attribute'), descriptorMap: new Map(), fixtureOverrides: overrides });

    expect(generated['valueKind']).toBe('TEXT');
    expect(pinned).toEqual({ ...generated, valueKind: 'DATE_TIME' });
  });

  it('applies the update values on top of the generated update', () => {
    const context = { descriptor: descriptor('Attribute'), descriptorMap: new Map(), fixtureOverrides: overrides };
    const updated = buildUpdateDataForContext(context, buildCreateDataForContext(context));

    expect(updated['valueKind']).toBe('DATE_TIME');
  });

  it('does not generate a pinned field, so a pattern its generator cannot satisfy does not throw', () => {
    const patterned = descriptor('Attribute');
    (patterned.attrDescriptors as unknown as Array<Record<string, unknown>>)[0]['pattern'] = '^[A-Z]{2}$';
    const pins: FixtureOverride[] = [{ entityName: 'Attribute', create: { name: 'HU' }, update: { name: 'DE' }, reason: 'test' }];
    const context = { descriptor: patterned, descriptorMap: new Map(), fixtureOverrides: pins };

    expect(() => buildCreateDataForContext({ ...context, fixtureOverrides: [] })).toThrow(/does not satisfy the declared pattern/);
    const created = buildCreateDataForContext(context);
    expect(created['name']).toBe('HU');
    expect(buildUpdateDataForContext(context, created)['name']).toBe('DE');
  });

  it('leaves an entity the overrides do not name untouched', () => {
    const data = buildCreateDataForContext({ descriptor: descriptor('Other'), descriptorMap: new Map(), fixtureOverrides: overrides });

    expect(data['valueKind']).toBe('TEXT');
  });
});

describe('optional dropdown fixture values', () => {
  it('leaves optional dropdowns out of create and update fixtures', () => {
    const document = descriptor('Document', [
      { attrName: 'sharing', formControlType: 'DROPDOWN', selectables: [{ value: 'OWNER_ONLY' }, { value: 'COMMON' }] },
    ]);
    const context = { descriptor: document, descriptorMap: new Map() };
    const created = buildCreateDataForContext(context);
    const updated = buildUpdateDataForContext(context, created);

    expect(created).not.toHaveProperty('sharing');
    expect(updated).not.toHaveProperty('sharing');
    expect(created['valueKind']).toBe('TEXT');
  });
});
