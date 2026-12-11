// eslint-disable-next-line @nx/enforce-module-boundaries
import { AbstractAttrDescriptor, BaseEntityAttrDescriptor, BaseEntityDescriptor, FlexboxDescriptor, FlexDirection, FormControlType } from '@processpuzzle/base-entity';
import { createDocumentReferenceAttrDescriptor } from '@processpuzzle/base-document';
import { TestEnum } from './test-entity';

const selectables = Object.keys(TestEnum)
  .filter((key) => Number.parseInt(key, 10) >= 0)
  .map((key: string) => ({ key: key, value: TestEnum[key as keyof typeof TestEnum] }));

function createTestEntityAttrDescriptors(): AbstractAttrDescriptor[] {
  const nameAttr = new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name', undefined, true);
  nameAttr.required = true;
  const descriptionAttr = new BaseEntityAttrDescriptor('description', FormControlType.TEXTAREA, 'Description');
  const booleanAttr = new BaseEntityAttrDescriptor('boolean', FormControlType.CHECKBOX, 'Boolean');
  const numberAttr = new BaseEntityAttrDescriptor('number', FormControlType.TEXT_BOX, 'Number', undefined, false, { inputType: 'number' });
  const dateAttr = new BaseEntityAttrDescriptor('date', FormControlType.DATE, 'Date', undefined, false, { inputType: 'date' });
  const lookupAttr = new BaseEntityAttrDescriptor('lookup', FormControlType.LOOKUP, 'Lookup', undefined, false);
  const documentAttr = createDocumentReferenceAttrDescriptor('documentId');
  const enumAttr = new BaseEntityAttrDescriptor('enumValue', FormControlType.DROPDOWN, 'Enum', selectables);
  const artifactAttr = new BaseEntityAttrDescriptor('artifact', FormControlType.ARTIFACT, 'Artifact');
  // The multi-valued variant of the same control: each upload adds a row instead of replacing the one there.
  const attachmentsAttr = new BaseEntityAttrDescriptor('attachments', FormControlType.ARTIFACT, 'Attachments');
  attachmentsAttr.multiplicity = '0..n';
  attachmentsAttr.hideInTable = true;
  const tagsAttr = new BaseEntityAttrDescriptor('tags', FormControlType.TAGS, 'Tags');
  // Containment with the child in a table of its own: `Test Entity Component` is persisted through its own
  // endpoint and points back here through `testEntityId`, so this attribute holds ids and deleting a row
  // destroys the component.
  const componentsAttr = new BaseEntityAttrDescriptor('components', FormControlType.COMPONENTS, 'Components');
  // The other containment variation: an `Embedded Component` has no endpoint of its own, so the rows are
  // edited inline here and travel inside this entity's payload.
  const embeddedComponentsAttr = new BaseEntityAttrDescriptor('embeddedComponents', FormControlType.EMBEDDED_COMPONENTS, 'Embedded Components');
  // Association: the rows point at entities that live on their own, so adding picks an existing one and
  // deleting a row only detaches the reference. Containment is what the two attributes above demonstrate.
  const relatedEntitiesAttr = new BaseEntityAttrDescriptor('relatedEntities', FormControlType.RELATED_ENTITIES, 'Related Entities');
  // Hidden from the table by default; the form shows the history and an editor for the next comment.
  const commentsAttr = new BaseEntityAttrDescriptor('comments', FormControlType.COMMENTS, 'Comments');
  // A postal address laid out the way its country writes it, shown on an OpenStreetMap map below the fields.
  const addressAttr = new BaseEntityAttrDescriptor('address', FormControlType.ADDRESS, 'Address');
  addressAttr.showMap = true;
  // The device's location, recorded by a button and shown read-only; the button is disabled without a GPS.
  const locationAttr = new BaseEntityAttrDescriptor('location', FormControlType.GEO_LOCATION, 'Location');
  locationAttr.hideInTable = true;
  const additionalPropertiesAttr = new BaseEntityAttrDescriptor('additionalProperties', FormControlType.ADDITIONAL_PROPERTIES, 'Additional Properties');
  lookupAttr.linkedEntityType = 'Trunk Data';
  componentsAttr.linkedEntityType = 'Test Entity Component';
  componentsAttr.hideInTable = true;
  embeddedComponentsAttr.linkedEntityType = 'Embedded Component';
  embeddedComponentsAttr.hideInTable = true;
  relatedEntitiesAttr.linkedEntityType = 'Related Entity';
  relatedEntitiesAttr.hideInTable = true;
  additionalPropertiesAttr.hideInTable = true;
  // Short values hug their columns, leaving the width to the name and the description.
  [booleanAttr, numberAttr, dateAttr, enumAttr].forEach((attr) => (attr.autosizeColumn = true));

  const column_1 = new FlexboxDescriptor([nameAttr, descriptionAttr, booleanAttr, artifactAttr, attachmentsAttr, additionalPropertiesAttr, relatedEntitiesAttr, commentsAttr], FlexDirection.COLUMN);
  const column_2 = new FlexboxDescriptor([numberAttr, dateAttr, lookupAttr, documentAttr, enumAttr, tagsAttr, addressAttr, locationAttr, componentsAttr, embeddedComponentsAttr], FlexDirection.COLUMN);
  const flexBoxContainer = new FlexboxDescriptor([column_1, column_2], FlexDirection.CONTAINER);
  flexBoxContainer.style = { 'column-gap': '20px' };
  return [flexBoxContainer];
}

export function createTestEntityDescriptor(): BaseEntityDescriptor {
  return new BaseEntityDescriptor({ entityName: 'Test Entity', attrDescriptors: createTestEntityAttrDescriptors() });
}
