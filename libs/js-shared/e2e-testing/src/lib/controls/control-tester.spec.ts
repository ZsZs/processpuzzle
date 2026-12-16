import { describe, expect, it } from 'vitest';
import type { BaseEntityAttrDescriptor, BaseEntityDescriptor } from '@processpuzzle/base-entity';
import {
  ArtifactControlTester,
  CommentsControlTester,
  ControlTester,
  RelationshipControlTester,
  artifactTestersFor,
  controlTestersFor,
  createControlTester,
  identificationAttrFromTesters,
  linkedFixtureAttrKey,
  parentReferenceAttrName,
  relationshipTestersFor,
} from './control-tester';

/**
 * Descriptors reach the suites as JSON off the application's registry endpoint, never as instances of the
 * `base-entity` classes — evaluating that Angular library in a Node process needs the JIT compiler. So the
 * fixtures here are the plain objects the suites actually receive, and the casts are the same ones the library
 * makes internally.
 */
type AttrFixture = { attrName: string; formControlType: string } & Record<string, unknown>;

function attr(fixture: AttrFixture): BaseEntityAttrDescriptor {
  return fixture as unknown as BaseEntityAttrDescriptor;
}

function descriptor(entityName: string, attrs: BaseEntityAttrDescriptor[]): BaseEntityDescriptor {
  return { entityName, attrDescriptors: attrs } as unknown as BaseEntityDescriptor;
}

describe('createControlTester', () => {
  it.each([
    ['TEXT_BOX', true],
    ['TEXTAREA', true],
    ['CHECKBOX', true],
    ['DATE', true],
    ['DROPDOWN', true],
    ['TAGS', true],
    ['COMMENTS', true],
    ['FOREIGN_KEY', true],
    ['LOOKUP', true],
  ])('treats %s as a form value', (formControlType, isInput) => {
    expect(createControlTester(attr({ attrName: 'a', formControlType })).isInput).toBe(isInput);
  });

  it.each(['RELATED_ENTITIES', 'COMPONENTS', 'EMBEDDED_COMPONENTS'])('keeps %s out of form filling — a relationship is not a scalar', (formControlType) => {
    const tester = createControlTester(attr({ attrName: 'children', formControlType }));

    expect(tester).toBeInstanceOf(RelationshipControlTester);
    expect(tester.isInput).toBe(false);
  });

  it.each([
    ['RELATED_ENTITIES', 'Delete related entity reference'],
    ['COMPONENTS', 'Delete component'],
    ['EMBEDDED_COMPONENTS', 'Delete embedded component'],
  ])('labels the row delete button of %s as the generated control does', (formControlType, label) => {
    const tester = createControlTester(attr({ attrName: 'children', formControlType })) as RelationshipControlTester;

    expect(tester.rowDeleteAriaLabel).toBe(label);
  });

  it('confirms a destructive row delete, but detaching a reference needs no dialog', () => {
    const association = createControlTester(attr({ attrName: 'refs', formControlType: 'RELATED_ENTITIES' })) as RelationshipControlTester;
    const containment = createControlTester(attr({ attrName: 'children', formControlType: 'COMPONENTS' })) as RelationshipControlTester;

    expect(association.confirmsDelete).toBe(false);
    expect(containment.confirmsDelete).toBe(true);
  });

  it.each(['RELATED_ENTITIES', 'COMPONENTS', 'EMBEDDED_COMPONENTS'])('addresses the row list of %s and titles its add button after the linked entity', (formControlType) => {
    const tester = createControlTester(attr({ attrName: 'children', formControlType, linkedEntityType: 'Child Entity' })) as RelationshipControlTester;

    expect(tester.innerLocator()).toBe('ul');
    expect(tester.addButtonName()).toBe('Add Child Entity');
  });

  it('titles the add button without a name when the descriptor reports no linked entity', () => {
    const tester = createControlTester(attr({ attrName: 'children', formControlType: 'COMPONENTS' })) as RelationshipControlTester;

    expect(tester.addButtonName()).toBe('Add ');
  });

  it('asserts no value on a relationship: the rows are the fieldset page object’s subject', async () => {
    const tester = createControlTester(attr({ attrName: 'children', formControlType: 'COMPONENTS' })) as RelationshipControlTester;

    await expect(tester.assertValue()).resolves.toBeUndefined();
  });

  it.each(['FLEX_BOX', 'LABEL', 'CALCULATED'])('keeps %s out of form filling — it holds no value of its own to fill', (formControlType) => {
    expect(createControlTester(attr({ attrName: 'layout', formControlType })).isInput).toBe(false);
  });

  it('gives a control the suites do not drive no inner locator and nothing to assert', async () => {
    const tester = createControlTester(attr({ attrName: 'layout', formControlType: 'FLEX_BOX' }));

    expect(tester.innerLocator()).toBe('');
    // Reached through the base signature, which is how the suites call it — the override ignores both arguments,
    // which is exactly the behaviour being pinned down.
    await expect(tester.assertValue({} as never, '')).resolves.toBeUndefined();
  });

  it('falls back to treating an unrecognised control type as an input', () => {
    // The generous default is deliberate: a control type added to base-entity should show up as a suite failing
    // to fill it, rather than as a suite silently skipping it.
    expect(createControlTester(attr({ attrName: 'novel', formControlType: 'SOMETHING_NEW' })).isInput).toBe(true);
  });
});

describe('TEXT_BOX fixture values', () => {
  const context = { descriptor: descriptor('Document', []), descriptorMap: new Map(), uniqueSuffix: 'e2e-mspt0-document-r0' };
  const slugPattern = '^[a-z0-9]+(-[a-z0-9]+)*$';

  it('writes sentence-shaped text where the attribute declares no pattern', () => {
    const tester = createControlTester(attr({ attrName: 'title', formControlType: 'TEXT_BOX', label: 'Title' }));

    expect(tester.createValue(context)).toBe('e2e-mspt0-document-r0 Test Title');
  });

  // The form itself rejects a value the pattern does not match, so a fixture that ignored the pattern would
  // leave Save disabled and the test would report a missing row rather than an invalid value.
  it('derives a dashed token where the attribute declares a pattern', () => {
    const tester = createControlTester(attr({ attrName: 'slug', formControlType: 'TEXT_BOX', label: 'Slug', pattern: slugPattern }));

    expect(tester.createValue(context)).toBe('e2e-mspt0-document-r0-test-slug');
  });

  it('does not leave separators from punctuation at either end of a dashed token', () => {
    const tester = createControlTester(attr({ attrName: 'slug', formControlType: 'TEXT_BOX', label: 'Slug!!!', pattern: slugPattern }));

    expect(tester.createValue(context)).toBe('e2e-mspt0-document-r0-test-slug');
  });

  it('keeps the run mark in front when it updates sentence-shaped text', () => {
    const tester = createControlTester(attr({ attrName: 'title', formControlType: 'TEXT_BOX', label: 'Title' }));

    expect(tester.updateValue(context, { title: 'e2e-mspt0-document-r0 Test Title' })).toBe('e2e-mspt0-document-r0 Updated Test Title');
  });

  it('keeps the update value inside the pattern too', () => {
    const tester = createControlTester(attr({ attrName: 'slug', formControlType: 'TEXT_BOX', label: 'Slug', pattern: slugPattern }));

    expect(tester.updateValue(context, { slug: 'e2e-mspt0-document-r0-test-slug' })).toBe('e2e-mspt0-document-r0-updated-test-slug');
  });

  // Deriving a string for an arbitrary regular expression is a different problem; failing here names the
  // descriptor, rather than leaving a save to fail for reasons the suite cannot explain.
  it('refuses to guess for a pattern the dashed token cannot satisfy', () => {
    const tester = createControlTester(attr({ attrName: 'code', formControlType: 'TEXT_BOX', label: 'Code', pattern: '^[0-9]{4}$' }));

    expect(() => tester.createValue(context)).toThrow(/does not satisfy the declared pattern/);
  });

  it('leaves a numeric text box numeric, pattern or not', () => {
    const tester = createControlTester(attr({ attrName: 'total', formControlType: 'TEXT_BOX', options: { inputType: 'number' } }));

    expect(tester.createValue(context)).toBe('123');
    expect(tester.updateValue(context, { total: '123' })).toBe('124');
  });
});

describe('TAGS fixture values', () => {
  const noContext = {} as never;

  it('generates string tags by default', () => {
    const tester = createControlTester(attr({ attrName: 'tags', formControlType: 'TAGS' }));

    expect(tester.createValue(noContext)).toBe('alpha,beta');
    expect(tester.updateValue(noContext, { tags: 'alpha,beta' })).toBe('alpha,beta,gamma');
  });

  it('generates numeric tags when inputType is number', () => {
    const tester = createControlTester(attr({ attrName: 'expectedStatusCodes', formControlType: 'TAGS', options: { inputType: 'number' } }));

    expect(tester.createValue(noContext)).toBe('200,201');
    expect(tester.updateValue(noContext, { expectedStatusCodes: '200,201' })).toBe('200,201,204');
  });
});

describe('COMMENTS fixture values', () => {
  it('writes a new comment on create and another one on update, never an edit of the first', () => {
    const tester = createControlTester(attr({ attrName: 'comments', formControlType: 'COMMENTS' }));

    expect(tester).toBeInstanceOf(CommentsControlTester);
    expect(tester.createValue({ uniqueSuffix: 'e2e-1' } as never)).toBe('Test comment e2e-1');
    expect(tester.createValue({} as never)).toBe('Test comment');
    expect(tester.updateValue({} as never, { comments: 'Test comment e2e-1' })).toBe('Updated Test comment e2e-1');
    expect(tester.updateValue({} as never, {})).toBe('Updated comment');
  });

  it('types into the new-comment editor, not into the history', () => {
    expect(createControlTester(attr({ attrName: 'comments', formControlType: 'COMMENTS' })).innerLocator()).toBe('[data-testid="new-comment-content"] [contenteditable="true"]');
  });
});

describe('DATE fixture values', () => {
  const noContext = {} as never;

  it('generates a calendar day for a date-only format, the default included', () => {
    const tester = createControlTester(attr({ attrName: 'born', formControlType: 'DATE' }));

    expect(tester.createValue(noContext)).toBe('2026-01-15');
    expect(tester.updateValue(noContext, { born: '2026-01-15' })).toBe('2026-02-20');
  });

  it('generates a local wall-clock time when the serialized format has a timeStyle', () => {
    const tester = createControlTester(attr({ attrName: 'seen', formControlType: 'DATE', dateFormat: { dateStyle: 'medium', timeStyle: 'short' } }));

    expect(tester.createValue(noContext)).toBe('2026-01-15T09:30');
    expect(tester.updateValue(noContext, { seen: '2026-01-15T09:30' })).toBe('2026-02-20T14:15');
  });
});

describe('DROPDOWN option values', () => {
  const dropdown = (fixture: Record<string, unknown>) => createControlTester(attr({ attrName: 'status', formControlType: 'DROPDOWN', ...fixture }));
  const noContext = {} as never;

  it('fills with the first option and updates to the second', () => {
    const tester = dropdown({ selectables: [{ value: 'OPEN' }, { value: 'CLOSED' }] });

    expect(tester.createValue(noContext)).toBe('OPEN');
    expect(tester.updateValue(noContext, { status: 'OPEN' })).toBe('CLOSED');
  });

  it('leaves the dropdown untouched when its fixture value is empty', async () => {
    await expect(dropdown({ selectables: [{ value: 'OWNER_ONLY' }, { value: 'COMMON' }] }).fill(noContext, '')).resolves.toBeUndefined();
  });

  it.each([
    [1, '1'],
    [true, 'true'],
    [10n, '10'],
  ])('carries a %s option value as the string the form data holds', (value, expected) => {
    expect(dropdown({ selectables: [{ value }] }).createValue(noContext)).toBe(expected);
  });

  it.each([['an object', {}] as const, ['a function', () => 'x'] as const, ['null', null] as const, ['undefined', undefined] as const])(
    'reports %s option value as absent rather than stringifying it into text no option carries',
    (_label, value) => {
      // Falling back is what a dropdown with too few options does, and it fails on the form rather than on a
      // value like "[object Object]" that no mat-option could ever match.
      const tester = dropdown({ selectables: [{ value }] });

      expect(tester.createValue(noContext)).toBe('');
      expect(tester.updateValue(noContext, { status: 'OPEN' })).toBe('OPEN');
    },
  );

  it('resolves selectables declared as a factory', () => {
    expect(dropdown({ selectables: () => [{ value: 'OPEN' }] }).createValue(noContext)).toBe('OPEN');
  });

  it('prefers the descriptor’s getSelectables over the raw property', () => {
    const tester = dropdown({ selectables: [{ value: 'RAW' }], getSelectables: () => [{ value: 'RESOLVED' }] });

    expect(tester.createValue(noContext)).toBe('RESOLVED');
  });

  it('has no value to offer when the descriptor declares no selectables', () => {
    const tester = dropdown({});

    expect(tester.createValue(noContext)).toBe('');
    expect(tester.updateValue(noContext, {})).toBe('');
  });
});

describe('ArtifactControlTester', () => {
  const artifactAttr = attr({ attrName: 'artifact', formControlType: 'ARTIFACT' });

  it('is what an ARTIFACT attribute resolves to', () => {
    expect(createControlTester(artifactAttr)).toBeInstanceOf(ArtifactControlTester);
  });

  it('stays out of form filling, which keeps the object store off the CRUD suite’s critical path', () => {
    expect(createControlTester(artifactAttr).isInput).toBe(false);
  });

  it('addresses the row list inside the fieldset', () => {
    expect(new ArtifactControlTester(artifactAttr).innerLocator()).toBe('ul');
  });

  it('names the buttons and the row delete control as ArtifactComponent authors them', () => {
    const tester = new ArtifactControlTester(artifactAttr);

    expect(tester.revealSelectorButtonName).toBe('Upload file');
    expect(tester.uploadButtonName).toBe('Upload');
    expect(tester.rowDeleteAriaLabel).toBe('Delete artifact reference');
  });

  it('asserts no value: what the control holds is a reference, not something readable off the form', async () => {
    await expect(new ArtifactControlTester(artifactAttr).assertValue()).resolves.toBeUndefined();
  });

  describe('multiValued', () => {
    const withMultiplicity = (multiplicity?: string, maxOccurs?: number) => new ArtifactControlTester(attr({ attrName: 'artifact', formControlType: 'ARTIFACT', multiplicity, maxOccurs }));

    it('is single-valued without a multiplicity, or with an upper bound of 1', () => {
      expect(new ArtifactControlTester(artifactAttr).multiValued).toBe(false);
      expect(withMultiplicity('0..1').multiValued).toBe(false);
      expect(withMultiplicity('1..x', 1).multiValued).toBe(false);
    });

    it('is multi-valued when the upper bound exceeds 1', () => {
      expect(withMultiplicity('0..n').multiValued).toBe(true);
      expect(withMultiplicity('1..n').upperBound).toBe(Infinity);
      expect(withMultiplicity('0..x', 3).upperBound).toBe(3);
      expect(withMultiplicity('0..x', 3).multiValued).toBe(true);
      expect(withMultiplicity('0..x').upperBound).toBe(1);
    });
  });

  describe('showsThumbnailFor', () => {
    it('expects a thumbnail for a raster image', () => {
      expect(new ArtifactControlTester(artifactAttr).showsThumbnailFor('image/png')).toBe(true);
    });

    it('expects a MIME icon for anything else', () => {
      expect(new ArtifactControlTester(artifactAttr).showsThumbnailFor('text/plain')).toBe(false);
    });

    it('honours an explicit showThumbnail: false even for an image', () => {
      const suppressed = attr({ attrName: 'artifact', formControlType: 'ARTIFACT', showThumbnail: false });

      expect(new ArtifactControlTester(suppressed).showsThumbnailFor('image/png')).toBe(false);
    });

    it('treats showThumbnail as opt-out: absent means the thumbnail is expected', () => {
      const explicit = attr({ attrName: 'artifact', formControlType: 'ARTIFACT', showThumbnail: true });

      expect(new ArtifactControlTester(explicit).showsThumbnailFor('image/jpeg')).toBe(true);
    });
  });
});

describe('tester selection over a descriptor', () => {
  const entity = descriptor('Test Entity', [
    attr({ attrName: 'name', formControlType: 'TEXT_BOX', isLinkToDetails: true }),
    attr({ attrName: 'hidden', formControlType: 'TEXT_BOX', visible: false }),
    attr({ attrName: 'readOnly', formControlType: 'TEXT_BOX', disabled: true }),
    attr({ attrName: 'children', formControlType: 'COMPONENTS' }),
    attr({ attrName: 'artifact', formControlType: 'ARTIFACT' }),
    attr({ attrName: 'layout', formControlType: 'FLEX_BOX' }),
  ]);

  it('returns only the scalar inputs, skipping the invisible and the disabled', () => {
    expect(controlTestersFor(entity).map((tester) => tester.attr.attrName)).toEqual(['name']);
  });

  it('returns the relationship attributes separately', () => {
    expect(relationshipTestersFor(entity).map((tester) => tester.attr.attrName)).toEqual(['children']);
  });

  it('returns the artifact attributes separately', () => {
    expect(artifactTestersFor(entity).map((tester) => tester.attr.attrName)).toEqual(['artifact']);
  });

  it('keeps the three sets disjoint, so no attribute is driven by two suites', () => {
    const named = (testers: ControlTester[]) => testers.map((tester) => tester.attr.attrName);
    const inputs = named(controlTestersFor(entity));
    const relationships = named(relationshipTestersFor(entity));
    const artifacts = named(artifactTestersFor(entity));

    expect(inputs.filter((name) => relationships.includes(name) || artifacts.includes(name))).toEqual([]);
    expect(relationships.filter((name) => artifacts.includes(name))).toEqual([]);
  });

  it('skips an invisible artifact attribute — there is nothing on the form to upload into', () => {
    const withHidden = descriptor('Test Entity', [attr({ attrName: 'artifact', formControlType: 'ARTIFACT', visible: false })]);

    expect(artifactTestersFor(withHidden)).toEqual([]);
  });

  it('finds the attribute that links to the detail form', () => {
    expect(identificationAttrFromTesters(entity)?.attrName).toBe('name');
  });

  it('reports no identification attribute when none is marked', () => {
    const anonymous = descriptor('Anonymous', [attr({ attrName: 'note', formControlType: 'TEXT_BOX' })]);

    expect(identificationAttrFromTesters(anonymous)).toBeUndefined();
  });
});

describe('parentReferenceAttrName', () => {
  const child = descriptor('Child', [
    attr({ attrName: 'name', formControlType: 'TEXT_BOX' }),
    attr({ attrName: 'ownerId', formControlType: 'FOREIGN_KEY', linkedEntityType: 'Owner' }),
    attr({ attrName: 'otherId', formControlType: 'FOREIGN_KEY', linkedEntityType: 'Other' }),
  ]);

  it('names the foreign key pointing back at the given owner', () => {
    expect(parentReferenceAttrName(child, 'Owner')).toBe('ownerId');
  });

  it('is undefined when the child holds no key to that owner', () => {
    expect(parentReferenceAttrName(child, 'Unrelated')).toBeUndefined();
  });
});

describe('linkedFixtureAttrKey', () => {
  it('qualifies the attribute with its entity, so two entities can share an attribute name', () => {
    expect(linkedFixtureAttrKey('Test Entity', 'ownerId')).toBe('Test Entity.ownerId');
  });
});
