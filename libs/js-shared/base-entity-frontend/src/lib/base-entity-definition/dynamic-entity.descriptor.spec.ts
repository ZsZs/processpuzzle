import { describe, expect, it } from 'vitest';
import { FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { FlexboxDescriptor, FlexDirection } from '../base-entity/flexboxDescriptor';
import { filterAttributeDescriptors } from '../base-entity/filter-attr-descriptor';
import { controlTypeOf, descriptorOf, referenceIdFieldOf } from './dynamic-entity.descriptor';
import { dynamicEntityTypeOf } from './dynamic-entity.facade';
import { EntityDefinition } from './entity-definition';
import { definitionLookup, ORDER_DEFINITION, ORDER_LINE_DEFINITION } from './test-entity-definition';

const lookup = definitionLookup();

function attrOf(definition: EntityDefinition, attrName: string) {
  return filterAttributeDescriptors(descriptorOf(definition, lookup).attrDescriptors).find((attrDescriptor) => attrDescriptor.attrName === attrName);
}

describe('descriptorOf', () => {
  it('marks runtime-defined entities as records supported by the Base Entity records API', () => {
    expect(descriptorOf(ORDER_DEFINITION, lookup).recordsTransferCode).toBe(ORDER_DEFINITION.code);
  });

  it('is read-only for a type a common shares with the organization, and editable otherwise', () => {
    expect(descriptorOf(ORDER_DEFINITION, lookup).isReadOnly).toBe(false);
    expect(descriptorOf(new EntityDefinition({ ...ORDER_DEFINITION, sharedFrom: 'starter-common' }), lookup).isReadOnly).toBe(true);
  });

  it('lets an owner organization edit its own records of an owner-written shared type only', () => {
    const definition = new EntityDefinition({
      ...ORDER_DEFINITION,
      sharedFrom: 'starter-common',
      sharing: { write: 'OWNER_ORG', visibility: 'PUBLIC' },
    });
    const descriptor = descriptorOf(definition, lookup);

    expect(descriptor.isReadOnly).toBe(false);
    expect(descriptor.isEditable?.({ id: 'owned', canWrite: true } as never)).toBe(true);
    expect(descriptor.isEditable?.({ id: 'other', canWrite: false } as never)).toBe(false);
    expect(descriptor.isDeletable?.({ id: 'other', canWrite: false } as never)).toBe(false);
  });

  it('shows a retired record without letting it be changed or deleted', () => {
    const descriptor = descriptorOf(ORDER_DEFINITION, lookup);

    expect(descriptor.isEditable?.({ id: '1' })).toBe(true);
    expect(descriptor.isEditable?.({ id: '1', retiredAt: '2026-11-16T10:00:00Z' } as never)).toBe(false);
    expect(descriptor.isDeletable?.({ id: '1', retiredAt: '2026-11-16T10:00:00Z' } as never)).toBe(false);
    expect(descriptor.isEditable?.(undefined as never)).toBe(true);
  });

  it('names the entity by the definition name, not by its code — the descriptor is what URLs and registries are keyed by', () => {
    const descriptor = descriptorOf(ORDER_DEFINITION, lookup);

    expect(descriptor.entityName).toBe('Order');
    expect(descriptor.scopeRoot()).toBe('order');
    expect(descriptor.i18nKey()).toBe('order._self');
  });

  it('orders the attributes by displayOrder, which is the form and table order', () => {
    const attrNames = descriptorOf(ORDER_DEFINITION, lookup).attrDescriptors.map((attrDescriptor) => attrDescriptor.attrName);

    expect(attrNames).toEqual(['orderNumber', 'customerName', 'status', 'total', 'shippingAddress', 'lineItems']);
  });

  it('keeps the arrival order of attributes that declare no displayOrder, so an unordered definition still renders as authored', () => {
    const definition: EntityDefinition = {
      code: 'unordered',
      name: 'Unordered',
      attributes: [
        { code: 'second', formControlType: 'TEXT' },
        { code: 'first', displayOrder: 1, formControlType: 'TEXT' },
        { code: 'third', formControlType: 'TEXT' },
      ],
    };

    expect(descriptorOf(definition, lookup).attrDescriptors.map((attrDescriptor) => attrDescriptor.attrName)).toEqual(['first', 'second', 'third']);
  });

  describe('layout', () => {
    const attributes = ['a', 'b', 'c', 'd', 'e'].map((code, index) => ({ code, displayOrder: index + 1, formControlType: 'TEXT' }));
    const rowsOf = (layout?: string[][]) => {
      const [column] = descriptorOf({ code: 'laid', name: 'Laid', layout, attributes }, lookup).attrDescriptors as FlexboxDescriptor[];
      return column.attrDescriptors.map((row) => (row as FlexboxDescriptor).attrDescriptors.map((attr) => attr.attrName));
    };

    it('arranges the attributes in the rows of the layout, in one column', () => {
      const [column] = descriptorOf({ code: 'laid', name: 'Laid', layout: [['a', 'b'], ['c']], attributes }, lookup).attrDescriptors as FlexboxDescriptor[];
      expect(column.direction).toBe(FlexDirection.COLUMN);
      expect((column.attrDescriptors[0] as FlexboxDescriptor).direction).toBe(FlexDirection.ROW);
      expect(rowsOf([['a', 'b'], ['c']])).toEqual([['a', 'b'], ['c'], ['d'], ['e']]);
    });

    it('puts an attribute no row names in a row of its own, and skips unknown or repeated codes', () => {
      expect(rowsOf([['b', 'zzz'], ['a', 'b']])).toEqual([['b'], ['a'], ['c'], ['d'], ['e']]);
    });

    it('stays a flat list without a layout', () => {
      expect(descriptorOf({ code: 'flat', name: 'Flat', attributes }, lookup).attrDescriptors.map((attr) => attr.attrName)).toEqual(['a', 'b', 'c', 'd', 'e']);
      expect(descriptorOf({ code: 'flat', name: 'Flat', layout: [], attributes }, lookup).attrDescriptors).toHaveLength(5);
    });

    it('keeps every attribute reachable through the flattening filter', () => {
      const descriptor = descriptorOf({ code: 'laid', name: 'Laid', layout: [['d', 'a']], attributes }, lookup);
      expect(filterAttributeDescriptors(descriptor.attrDescriptors).map((attr) => attr.attrName)).toEqual(['d', 'a', 'b', 'c', 'e']);
    });
  });

  it('labels an attribute by its authored name, falling back to the code', () => {
    expect(attrOf(ORDER_DEFINITION, 'orderNumber')?.label).toBe('Order #');
    expect(attrOf({ code: 'x', name: 'X', attributes: [{ code: 'unnamed', formControlType: 'TEXT' }] }, 'unnamed')?.label).toBe('unnamed');
  });

  it('carries required through, so the generated form validates what the backend would reject', () => {
    expect(attrOf(ORDER_DEFINITION, 'orderNumber')?.required).toBe(true);
    expect(attrOf(ORDER_DEFINITION, 'total')?.required).toBe(false);
  });

  it('propagates defaultAvatar to attribute descriptor', () => {
    const definition: EntityDefinition = {
      code: 'user',
      name: 'User',
      attributes: [{ code: 'avatar', formControlType: 'AVATAR', defaultAvatar: 'sailing' }],
    };

    expect(attrOf(definition, 'avatar')?.defaultAvatar).toBe('sailing');
  });

  it('carries the map options of an ADDRESS attribute through, and of no other', () => {
    const definition: EntityDefinition = {
      code: 'customer',
      name: 'Customer',
      attributes: [
        { code: 'address', formControlType: 'ADDRESS', showMap: true, mapProvider: 'GOOGLE', defaultCountry: 'HU' },
        { code: 'plain', formControlType: 'ADDRESS' },
        { code: 'street', formControlType: 'TEXT', showMap: true, defaultCountry: 'HU' },
      ],
    };

    expect(attrOf(definition, 'address')).toMatchObject({ showMap: true, mapProvider: 'GOOGLE', defaultCountry: 'HU' });
    expect(attrOf(definition, 'plain')).toMatchObject({ showMap: false, mapProvider: undefined, defaultCountry: undefined });
    expect(attrOf(definition, 'street')).toMatchObject({ showMap: undefined, defaultCountry: undefined });
  });

  it('carries the options of a QUANTITY, MONEY or DIMENSIONS attribute through, each to its own control only', () => {
    const definition: EntityDefinition = {
      code: 'item',
      name: 'Item',
      attributes: [
        { code: 'weight', formControlType: 'QUANTITY', quantityKind: 'MASS', allowedUnits: ['kg', 'g'], defaultUnit: 'kg', scale: 3, allowedCurrencies: ['EUR'] },
        { code: 'price', formControlType: 'MONEY', allowedCurrencies: ['EUR', 'HUF'], defaultCurrency: 'HUF', scale: 2, allowedUnits: ['kg'] },
        { code: 'size', formControlType: 'DIMENSIONS', dimensionCount: 3, allowedUnits: ['cm'], defaultUnit: 'cm', scale: 1, quantityKind: 'MASS' },
        { code: 'flat', formControlType: 'DIMENSIONS' },
        { code: 'bare', formControlType: 'QUANTITY', allowedUnits: [] },
        { code: 'note', formControlType: 'TEXT', quantityKind: 'MASS', scale: 2, defaultCurrency: 'EUR', dimensionCount: 3 },
      ],
    };

    expect(attrOf(definition, 'weight')).toMatchObject({ quantityKind: 'MASS', allowedUnits: ['kg', 'g'], defaultUnit: 'kg', scale: 3, allowedCurrencies: undefined });
    expect(attrOf(definition, 'price')).toMatchObject({ allowedCurrencies: ['EUR', 'HUF'], defaultCurrency: 'HUF', allowedUnits: undefined, scale: undefined });
    expect(attrOf(definition, 'size')).toMatchObject({ dimensionCount: 3, allowedUnits: ['cm'], defaultUnit: 'cm', scale: 1, quantityKind: undefined });
    expect(attrOf(definition, 'flat')?.dimensionCount).toBe(2);
    expect(attrOf(definition, 'bare')?.allowedUnits).toBeUndefined();
    expect(attrOf(definition, 'note')).toMatchObject({ quantityKind: undefined, scale: undefined, defaultCurrency: undefined, dimensionCount: undefined });
  });

  it('carries autosizeColumn through, so the list hugs the columns the author asked it to', () => {
    const definition = { code: 'x', name: 'X', attributes: [{ code: 'hugging', formControlType: 'TEXT', autosizeColumn: true }, { code: 'filling', formControlType: 'TEXT' }] };

    expect(attrOf(definition, 'hugging')?.autosizeColumn).toBe(true);
    expect(attrOf(definition, 'filling')?.autosizeColumn).toBe(false);
  });

  it('carries hideInTable through for authored attributes', () => {
    const definition = { code: 'x', name: 'X', attributes: [{ code: 'internal', formControlType: 'TEXT', hideInTable: true }] };

    expect(attrOf(definition, 'internal')?.hideInTable).toBe(true);
  });

  it('marks the isLinkToDetails attribute, which is what the list links from and the status bar names', () => {
    const descriptor = descriptorOf(ORDER_DEFINITION, lookup);

    expect(descriptor.componentIdentification()).toBe('orderNumber');
    expect(descriptor.titleAttrName()).toBe('orderNumber');
  });

  it('leaves entityTitle unset, so the status bar names the row and not the type', () => {
    // Not redundant with the assertion above: `entityTitle` is an *override* the status bar prefers over
    // `titleAttrName()`, so setting it to the definition's name made every crumb read `Order` where it
    // should read `ORD-1001` — with `titleAttrName()` still returning the right answer, unused.
    expect(descriptorOf(ORDER_DEFINITION, lookup).entityTitle).toBe('');
    expect(descriptorOf(ORDER_LINE_DEFINITION, lookup).entityTitle).toBe('');
  });

  it('turns enumValues into the dropdown options', () => {
    expect(attrOf(ORDER_DEFINITION, 'status')?.getSelectables()).toEqual([
      { key: 'DRAFT', value: 'DRAFT' },
      { key: 'CONFIRMED', value: 'CONFIRMED' },
      { key: 'SHIPPED', value: 'SHIPPED' },
      { key: 'DELIVERED', value: 'DELIVERED' },
      { key: 'CANCELLED', value: 'CANCELLED' },
    ]);
  });

  it('leaves selectables undefined for an attribute with no enumValues, rather than an empty option list', () => {
    expect(attrOf(ORDER_DEFINITION, 'customerName')?.getSelectables()).toBeUndefined();
  });

  // The contract names its links by definition code; every descriptor API — embeddedAttrFor,
  // isComponentOf, the navigator — compares entity names.
  it('translates a linked definition code into the linked entity name', () => {
    expect(attrOf(ORDER_DEFINITION, 'lineItems')?.linkedEntityType).toBe('Order Line');
    expect(descriptorOf(ORDER_DEFINITION, lookup).embeddedAttrFor('Order Line')?.attrName).toBe('lineItems');
  });

  it('leaves a link to a definition nothing answers to unresolved rather than passing the raw code on', () => {
    const definition: EntityDefinition = { code: 'x', name: 'X', attributes: [{ code: 'ref', formControlType: 'EMBEDDED_COMPONENTS', linkedEntityType: 'deleted' }] };

    expect(attrOf(definition, 'ref')?.linkedEntityType).toBeUndefined();
  });

  it('hides an embedded list from the table — a list of sub-forms is not a cell', () => {
    expect(attrOf(ORDER_DEFINITION, 'lineItems')?.hideInTable).toBe(true);
    expect(attrOf(ORDER_DEFINITION, 'customerName')?.hideInTable).toBe(false);
  });

  it('declares the embedded parents by name, so the child knows which aggregate may carry it', () => {
    const descriptor = descriptorOf(ORDER_LINE_DEFINITION, lookup);

    expect(descriptor.isEmbedded).toBe(true);
    expect(descriptor.componentParents).toEqual(['Order']);
    expect(descriptor.isComponentOf('Order')).toBe(true);
    // An embedded component is located by its position in the payload, never by a foreign key.
    expect(descriptor.parentReferenceAttrName()).toBeUndefined();
  });

  /**
   * `BaseEntityDescriptor` throws on `isEmbedded` with no parent. A definition naming a parent this tenant
   * has since deleted would otherwise take the whole route down while the router is building children.
   */
  it('drops isEmbedded when no parent name resolves, rather than throwing while routes are built', () => {
    const orphan: EntityDefinition = { code: 'orphan', name: 'Orphan', isEmbedded: true, componentParents: ['gone'], attributes: [] };

    expect(() => descriptorOf(orphan, lookup)).not.toThrow();
    expect(descriptorOf(orphan, lookup).isEmbedded).toBe(false);
  });
});

describe('descriptorOf embedded components', () => {
  const PARENT = { ...ORDER_DEFINITION, code: 'race-parent', name: 'Race parent' };
  const CHILD = { ...ORDER_LINE_DEFINITION, code: 'race-child', name: 'Race child', isEmbedded: true, componentParents: ['race-parent'], sharedFrom: 'starter-common', sharing: undefined };

  it('takes the write policy of its parent, since a component has no sharing of its own', () => {
    const ownedLookup = definitionLookup([new EntityDefinition({ ...PARENT, sharedFrom: 'starter-common', sharing: { write: 'OWNER_ORG', visibility: 'PUBLIC' } }), new EntityDefinition(CHILD)]);
    const descriptor = descriptorOf(new EntityDefinition(CHILD), ownedLookup);

    expect(descriptor.isReadOnly).toBe(false);
    expect(descriptor.isEditable?.({ id: 'owned', canWrite: true } as never)).toBe(true);
  });

  it('stays read-only when its parent is not written by the owner organization', () => {
    const commonLookup = definitionLookup([new EntityDefinition({ ...PARENT, sharedFrom: 'starter-common', sharing: { write: 'COMMON_ADMIN', visibility: 'PUBLIC' } }), new EntityDefinition(CHILD)]);

    expect(descriptorOf(new EntityDefinition(CHILD), commonLookup).isReadOnly).toBe(true);
  });

  it('stops walking parents that refer to each other instead of looping', () => {
    const cycleA = { ...CHILD, code: 'cycle-a', componentParents: ['cycle-b'] };
    const cycleB = { ...CHILD, code: 'cycle-b', componentParents: ['cycle-a'] };
    const cycleLookup = definitionLookup([new EntityDefinition(cycleA), new EntityDefinition(cycleB)]);

    expect(descriptorOf(new EntityDefinition(cycleA), cycleLookup).isReadOnly).toBe(true);
  });
});

describe('controlTypeOf', () => {
  // The contract's enum is a superset of the frontend's: it names value kinds where the frontend names the
  // widget it renders them with. Every value on the right has to be a key of FORM_CONTROL_COMPONENTS.
  it.each([
    ['TEXT', FormControlType.TEXT_BOX],
    ['TEXT_BOX', FormControlType.TEXT_BOX],
    ['NUMBER', FormControlType.TEXT_BOX],
    ['TEXTAREA', FormControlType.TEXTAREA],
    ['BOOLEAN', FormControlType.CHECKBOX],
    ['CHECKBOX', FormControlType.CHECKBOX],
    ['DATE', FormControlType.DATE],
    ['DATE_TIME', FormControlType.DATE],
    ['ENUM_SELECT', FormControlType.DROPDOWN],
    ['DROPDOWN', FormControlType.DROPDOWN],
    ['RADIO', FormControlType.RADIO],
    ['TAGS', FormControlType.TAGS],
    ['COMMENTS', FormControlType.COMMENTS],
    ['ADDRESS', FormControlType.ADDRESS],
    ['GEO_LOCATION', FormControlType.GEO_LOCATION],
    ['LINK', FormControlType.LINK],
    ['QUANTITY', FormControlType.QUANTITY],
    ['MONEY', FormControlType.MONEY],
    ['DIMENSIONS', FormControlType.DIMENSIONS],
    ['ARTIFACT', FormControlType.ARTIFACT],
    ['AVATAR', FormControlType.AVATAR],
    ['STATIC_IMAGE', FormControlType.STATIC_IMAGE],
    ['FOREIGN_KEY', FormControlType.FOREIGN_KEY],
    ['EMBEDDED_COMPONENTS', FormControlType.EMBEDDED_COMPONENTS],
    ['EMBEDDED_LIST', FormControlType.EMBEDDED_LIST],
    ['EMBEDDED_OBJECT', FormControlType.EMBEDDED_OBJECT],
    ['COMPONENTS', FormControlType.COMPONENTS],
    ['RELATED_ENTITIES', FormControlType.RELATED_ENTITIES],
    ['ADDITIONAL_PROPERTIES', FormControlType.ADDITIONAL_PROPERTIES],
    ['LOOKUP', FormControlType.LOOKUP],
    ['LABEL', FormControlType.LABEL],
    ['CREATION_TIME', FormControlType.CREATION_TIME],
    ['TITLE', FormControlType.TITLE],
    ['FLEX_BOX', FormControlType.FLEX_BOX],
  ])('maps the contract %s onto %s', (formControlType, expected) => {
    expect(controlTypeOf({ code: 'attr', formControlType })).toBe(expected);
  });

  // A definition may name a control this frontend has not caught up to. Degrading at the one field beats
  // 'Undefined form control type' from BaseEntityFormBuilder, which takes the whole form down.
  it('falls back to a text box for a control type it does not know', () => {
    expect(controlTypeOf({ code: 'attr', formControlType: 'SIGNATURE_PAD' })).toBe(FormControlType.TEXT_BOX);
  });

  it('gives a numeric attribute a numeric input, by control type or by value kind', () => {
    expect(attrOf(ORDER_LINE_DEFINITION, 'quantity')?.options.inputType).toBe('number');
    expect(attrOf(ORDER_LINE_DEFINITION, 'productName')?.options.inputType).toBe('text');
  });
});

describe('referenceIdFieldOf', () => {
  /**
   * The one that is not cosmetic: with no referenceIdField, `rowId()` reads a non-existent `id`, returns ''
   * and `indexOfRow` answers -1 for every row — so no embedded form can be opened at all.
   */
  it('identifies an embedded row by the child definition title attribute', () => {
    expect(referenceIdFieldOf({ code: 'lineItems', formControlType: 'EMBEDDED_COMPONENTS', linkedEntityType: 'order-line' }, lookup)).toBe('productName');
    expect(attrOf(ORDER_DEFINITION, 'lineItems')?.referenceIdField).toBe('productName');
  });

  /**
   * The whole failure mode above, reachable by forgetting one checkbox while authoring — so an embedded
   * child that names no title attribute is keyed by its leading field instead of by an `id` it cannot have.
   */
  it('keys an embedded child that declares no title attribute by its leading attribute', () => {
    const child: EntityDefinition = {
      code: 'keyed',
      name: 'Keyed',
      isEmbedded: true,
      componentParents: ['order'],
      attributes: [
        { code: 'note', formControlType: 'TEXTAREA', displayOrder: 2 },
        { code: 'label', formControlType: 'TEXT', displayOrder: 1 },
      ],
    };

    expect(referenceIdFieldOf({ code: 'rows', formControlType: 'EMBEDDED_COMPONENTS', linkedEntityType: 'keyed' }, definitionLookup([child]))).toBe('label');
  });

  it('falls back to id for a child that is not embedded, keeping the default behaviour for rows that carry ids', () => {
    const child: EntityDefinition = { code: 'keyed', name: 'Keyed', attributes: [{ code: 'label', formControlType: 'TEXT' }] };

    expect(referenceIdFieldOf({ code: 'rows', formControlType: 'EMBEDDED_COMPONENTS', linkedEntityType: 'keyed' }, definitionLookup([child]))).toBe('id');
  });

  it('falls back to id for an embedded child with no attributes at all', () => {
    const child: EntityDefinition = { code: 'keyed', name: 'Keyed', isEmbedded: true, componentParents: ['order'] };

    expect(referenceIdFieldOf({ code: 'rows', formControlType: 'EMBEDDED_COMPONENTS', linkedEntityType: 'keyed' }, definitionLookup([child]))).toBe('id');
  });

  it('falls back to id when the attribute names no child at all', () => {
    expect(referenceIdFieldOf({ code: 'rows', formControlType: 'EMBEDDED_COMPONENTS' }, lookup)).toBe('id');
  });

  it('uses a stable id for an embedded child titled by a foreign key and keeps the reference as a legacy fallback', () => {
    const child: EntityDefinition = {
      code: 'field-mark',
      name: 'Field mark',
      isEmbedded: true,
      componentParents: ['lap'],
      attributes: [{ code: 'kind', formControlType: 'FOREIGN_KEY', isLinkToDetails: true }],
    };
    const parent: EntityDefinition = {
      code: 'lap',
      name: 'Lap',
      attributes: [{ code: 'fieldMarks', formControlType: 'EMBEDDED_COMPONENTS', linkedEntityType: 'field-mark' }],
    };
    const fieldMarks = descriptorOf(parent, definitionLookup([child, parent])).attrDescriptors[0] as BaseEntityAttrDescriptor;

    expect(fieldMarks.referenceIdField).toBe('id');
    expect(Reflect.get(fieldMarks, 'referenceIdFieldFallback')).toBe('kind');
  });

  it('gives each new embedded record a stable unique id', () => {
    const entityType = dynamicEntityTypeOf({
      code: 'field-mark',
      name: 'Field mark',
      isEmbedded: true,
      attributes: [{ code: 'kind', formControlType: 'FOREIGN_KEY', isLinkToDetails: true }],
    });
    const first = new entityType();
    const second = new entityType();

    expect(first.id).toEqual(expect.any(String));
    expect(second.id).toEqual(expect.any(String));
    expect(first.id).not.toBe(second.id);
  });

  it('leaves other embedded entities on their existing identifying field', () => {
    const entityType = dynamicEntityTypeOf({
      code: 'app-region',
      name: 'App Region',
      isEmbedded: true,
      attributes: [{ code: 'type', formControlType: 'TEXT', isLinkToDetails: true }],
    });

    expect(new entityType().id).toBeUndefined();
  });

describe('descriptorOf dateFormat', () => {
  const definition: EntityDefinition = {
    code: 'person',
    name: 'Person',
    attributes: [
      { code: 'born', valueKind: 'DATE', formControlType: 'DATE', dateFormat: { dateStyle: 'short' } },
      { code: 'seen', valueKind: 'DATE_TIME', formControlType: 'DATE_TIME' },
      { code: 'name', valueKind: 'TEXT', formControlType: 'TEXT' },
    ],
  };

  it('resolves an authored format with the defaults of its value kind', () => {
    expect(attrOf(definition, 'born')?.dateFormat).toEqual({ dateStyle: 'short', timeStyle: 'none' });
  });

  it('gives a DATE_TIME attribute without a format of its own a time field', () => {
    expect(attrOf(definition, 'seen')?.formControlType).toBe(FormControlType.DATE);
    expect(attrOf(definition, 'seen')?.dateFormat).toEqual({ dateStyle: 'medium', timeStyle: 'short' });
  });

  it('leaves a non-date attribute without a format', () => {
    expect(attrOf(definition, 'name')?.dateFormat).toBeUndefined();
  });
});
});
