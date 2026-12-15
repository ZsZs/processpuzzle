import { AbstractAttrDescriptor, BaseEntityAttrDescriptor, BaseEntityDescriptor, FlexboxDescriptor, FlexDirection, FormControlType, REALM_ROLE_SUGGESTIONS, toSelectables } from '@processpuzzle/base-entity';
import { DOCUMENT_I18N_SCOPE } from '../base-document.i18n';
import { DOCUMENT_SLUG_PATTERN, DOCUMENT_SOURCE_LOCALES, DocumentKind, DocumentSharing } from './base-document';
import { DOCUMENT_ENTITY_NAME, DOCUMENT_INPUT_PORT_ENTITY_NAME, DOCUMENT_OUTPUT_PORT_ENTITY_NAME } from './document-entity-names';
import { DOCUMENT_PORT_ID_FIELD } from './document-port.descriptors';
import { DOCUMENT_CONTENT_TAB } from '../feature/document-content-tab';
import { DOCUMENT_SIGN_TAB } from '../feature/document-sign/document-sign-tab';
import { DOCUMENT_PREVIEW_TAB } from '../feature/report/document-preview-tab';

export { DOCUMENT_ENTITY_NAME };

const sourceLocaleSelectables = toSelectables([...DOCUMENT_SOURCE_LOCALES]);
const kindSelectables = toSelectables(Object.values(DocumentKind));
const sharingSelectables = toSelectables(Object.values(DocumentSharing));

function createDocumentAttrDescriptors(): AbstractAttrDescriptor[] {
  // Required and pattern-validated because the contract makes it both: `POST /documents` and
  // `PUT .../properties` reject a body without a slug, and one whose slug is not `[a-z0-9-]` — so the form
  // says so where it was typed rather than surfacing the server's validation message.
  const slugAttr = new BaseEntityAttrDescriptor('slug', FormControlType.TEXT_BOX, 'Slug');
  slugAttr.required = true;
  slugAttr.pattern = DOCUMENT_SLUG_PATTERN;
  slugAttr.placeholder = 'URL key, unique in the organization, e.g. getting-started';

  const titleAttr = new BaseEntityAttrDescriptor('title', FormControlType.TEXT_BOX, 'Title', undefined, true);
  titleAttr.required = true;
  titleAttr.isHeading = true;

  // Required: the contract defaults it, but an empty dropdown would send `null` back and read as a choice.
  const kindAttr = new BaseEntityAttrDescriptor('kind', FormControlType.DROPDOWN, 'Kind', kindSelectables);
  kindAttr.required = true;

  const subjectAttr = new BaseEntityAttrDescriptor('subject', FormControlType.TEXT_BOX, 'Subject');
  subjectAttr.placeholder = 'What the document is about, one line';
  subjectAttr.hideInTable = true;

  const descriptionAttr = new BaseEntityAttrDescriptor('description', FormControlType.TEXTAREA, 'Description');

  const authorAttr = new BaseEntityAttrDescriptor('author', FormControlType.TEXT_BOX, 'Author');
  authorAttr.placeholder = 'Byline; defaults to whoever created the document';
  authorAttr.hideInTable = true;

  // A closed list rather than a patterned text box: `Locale` admits every BCP-47 tag, and the ones an
  // application has translations for are what a source locale can honestly be. See DOCUMENT_SOURCE_LOCALES.
  const sourceLocaleAttr = new BaseEntityAttrDescriptor('sourceLocale', FormControlType.DROPDOWN, 'Source locale', sourceLocaleSelectables);
  sourceLocaleAttr.required = true;

  const isPublicAttr = new BaseEntityAttrDescriptor('isPublic', FormControlType.CHECKBOX, 'Public');
  isPublicAttr.description = 'Published content is readable without authentication; reader roles are then ignored';

  // Chosen once, when the document is created, and then the server's: `PUT .../properties` carries no sharing, so a
  // save cannot move a document in or out of a common. Left empty, the document stays private to the organization.
  const sharingAttr = new BaseEntityAttrDescriptor('sharing', FormControlType.DROPDOWN, 'Share in common', sharingSelectables);
  sharingAttr.createOnly = true;
  sharingAttr.hideInTable = true;

  // Plain role names by contract, with no referential link to a role registry — so a chip list, not a picker
  // over some list this form would have to invent. Empty means "any authenticated member".
  const readerRolesAttr = new BaseEntityAttrDescriptor('readerRoles', FormControlType.TAGS, 'Reader roles');
  readerRolesAttr.hideInTable = true;
  readerRolesAttr.tagSuggestions = REALM_ROLE_SUGGESTIONS;

  const editorRolesAttr = new BaseEntityAttrDescriptor('editorRoles', FormControlType.TAGS, 'Editor roles');
  editorRolesAttr.hideInTable = true;
  editorRolesAttr.tagSuggestions = REALM_ROLE_SUGGESTIONS;

  const publisherRolesAttr = new BaseEntityAttrDescriptor('publisherRoles', FormControlType.TAGS, 'Publisher roles');
  publisherRolesAttr.hideInTable = true;
  publisherRolesAttr.tagSuggestions = REALM_ROLE_SUGGESTIONS;

  const inputPortsAttr = new BaseEntityAttrDescriptor('inputPorts', FormControlType.EMBEDDED_COMPONENTS, 'Input ports');
  inputPortsAttr.linkedEntityType = DOCUMENT_INPUT_PORT_ENTITY_NAME;
  // A port has no `id` in the contract; `name` is what identifies it. See DOCUMENT_PORT_ID_FIELD.
  inputPortsAttr.referenceIdField = DOCUMENT_PORT_ID_FIELD;
  inputPortsAttr.hideInTable = true;

  const outputPortsAttr = new BaseEntityAttrDescriptor('outputPorts', FormControlType.EMBEDDED_COMPONENTS, 'Output ports');
  outputPortsAttr.linkedEntityType = DOCUMENT_OUTPUT_PORT_ENTITY_NAME;
  outputPortsAttr.referenceIdField = DOCUMENT_PORT_ID_FIELD;
  outputPortsAttr.hideInTable = true;

  // Deliberately no `blocks` attribute here. Content is edited by DocumentEditorComponent
  // through DocumentContentService's block-level endpoints, not through this form — see
  // BaseDocumentContainerComponent for how the two are composed on one screen, and
  // BaseDocumentService.updateProperties/DocumentPropertiesInput for why this form's save
  // is structurally incapable of touching blocks even by accident.
  const identityRow = new FlexboxDescriptor([slugAttr, titleAttr, sourceLocaleAttr], FlexDirection.ROW);
  identityRow.style = { 'column-gap': '10px' };
  const aboutRow = new FlexboxDescriptor([kindAttr, subjectAttr, authorAttr], FlexDirection.ROW);
  aboutRow.style = { 'column-gap': '10px' };
  const accessRow = new FlexboxDescriptor([isPublicAttr, sharingAttr, readerRolesAttr, editorRolesAttr, publisherRolesAttr], FlexDirection.ROW);
  accessRow.style = { 'column-gap': '10px' };
  const portsRow = new FlexboxDescriptor([inputPortsAttr, outputPortsAttr], FlexDirection.ROW);
  portsRow.style = { 'column-gap': '10px' };

  const container = new FlexboxDescriptor([identityRow, aboutRow, descriptionAttr, accessRow, portsRow], FlexDirection.COLUMN);
  container.style = { 'row-gap': '5px' };
  return [container];
}

/** A foreign-key attribute that selects a base document and marks its label as a document. */
export function createDocumentReferenceAttrDescriptor(attrName: string, label = 'Document'): BaseEntityAttrDescriptor {
  const descriptor = new BaseEntityAttrDescriptor(attrName, FormControlType.FOREIGN_KEY, label);
  descriptor.linkedEntityType = DOCUMENT_ENTITY_NAME;
  descriptor.linkedEntityIcon = 'article';
  return descriptor;
}

export function createDocumentDescriptor(): BaseEntityDescriptor {
  return new BaseEntityDescriptor({
    entityName: DOCUMENT_ENTITY_NAME,
    attrDescriptors: createDocumentAttrDescriptors(),
    extraTabs: [DOCUMENT_CONTENT_TAB, DOCUMENT_PREVIEW_TAB, DOCUMENT_SIGN_TAB],
    i18nScope: DOCUMENT_I18N_SCOPE,
  });
}
