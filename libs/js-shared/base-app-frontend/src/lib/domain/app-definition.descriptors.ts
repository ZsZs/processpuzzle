import { AbstractAttrDescriptor, AllowedProperty, BaseEntityAttrDescriptor, BaseEntityDescriptor, DEFAULT_DATE_TIME_FORMAT, FlexboxDescriptor, FlexDirection, FormControlType, toSelectables } from '@processpuzzle/base-entity';
import { AppAssetsAttrDescriptor } from './app-assets-control.component';
import { AppTranslationsAttrDescriptor } from './app-translations-control.component';
import { APP_DEFINITION_I18N_SCOPE } from '../base-app.i18n';
import { AppDefinitionStatus, COLOR_SCHEMES, LAYOUT_PRESETS, MATERIAL_THEMES, SIDENAV_MODES } from './app-definition';
import { APP_CONTEXT_ENTITY_NAME, APP_DEFINITION_ENTITY_NAME, APP_MODULE_MOUNT_ENTITY_NAME, APP_REGION_ENTITY_NAME, APP_ROUTE_ENTITY_NAME } from './app-entity-names';
import { APP_MODULE_MOUNT_ID_FIELD } from './module-mount.descriptors';
import { APP_CONTEXT_ID_FIELD } from './working-context.descriptors';
import { APP_REGION_ID_FIELD } from './region-definition.descriptors';
import { APP_ROUTE_ID_FIELD } from './route-definition.descriptors';

export { APP_DEFINITION_ENTITY_NAME };

const statusSelectables = toSelectables(Object.keys(AppDefinitionStatus));

/** The `--pp-*` tokens a theme may override, as `PpThemeTokens` lists them, with a name a user recognizes. */
const THEME_TOKENS: AllowedProperty[] = [
  { key: '--pp-surface-sidenav', label: 'Sidenav background', valueEditor: 'color' },
  { key: '--pp-on-sidenav', label: 'Sidenav text', valueEditor: 'color' },
  { key: '--pp-surface-header', label: 'Header and footer background', valueEditor: 'color' },
  { key: '--pp-on-header', label: 'Header and footer text', valueEditor: 'color' },
  { key: '--pp-surface-base', label: 'Page background', valueEditor: 'color' },
  { key: '--pp-surface-card', label: 'Card background', valueEditor: 'color' },
  { key: '--pp-button-primary-bg', label: 'Primary button background', valueEditor: 'color' },
  { key: '--pp-button-primary-text', label: 'Primary button text', valueEditor: 'color' },
  { key: '--pp-button-secondary-bg', label: 'Secondary button background', valueEditor: 'color' },
  { key: '--pp-button-secondary-text', label: 'Secondary button text', valueEditor: 'color' },
  { key: '--pp-button-delete-bg', label: 'Delete button background', valueEditor: 'color' },
  { key: '--pp-button-delete-text', label: 'Delete button text', valueEditor: 'color' },
  { key: '--pp-chip-bg', label: 'Chip background', valueEditor: 'color' },
  { key: '--pp-chip-text', label: 'Chip text', valueEditor: 'color' },
  { key: '--pp-color-white', label: 'Base color: white', valueEditor: 'color' },
  { key: '--pp-color-light-green', label: 'Base color: light green', valueEditor: 'color' },
  { key: '--pp-color-light-blue', label: 'Base color: light blue', valueEditor: 'color' },
  { key: '--pp-color-dark-blue', label: 'Base color: dark blue', valueEditor: 'color' },
];

function createAppDefinitionAttrDescriptors(): AbstractAttrDescriptor[] {
  // The id is what opens the application from the list: it is the one value of the row that is unique and never empty,
  // where the name is free text. The name stays the heading of the form.
  const idAttr = new BaseEntityAttrDescriptor('id', FormControlType.TEXT_BOX, 'Id', undefined, true);
  idAttr.required = true;
  idAttr.placeholder = 'Unique within the organization, e.g. claims-app';

  const nameAttr = new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name');
  nameAttr.required = true;
  nameAttr.isHeading = true;

  const translocoIdAttr = new BaseEntityAttrDescriptor('translocoId', FormControlType.TEXT_BOX, 'Transloco Id');
  translocoIdAttr.placeholder = 'Translation key of the application name';
  translocoIdAttr.hideInTable = true;

  const descriptionAttr = new BaseEntityAttrDescriptor('description', FormControlType.TEXTAREA, 'Description');
  descriptionAttr.styleClass = 'full-width';
  descriptionAttr.hideInTable = true;

  // Server-assigned: shown so the designer can see where a definition stands, never edited here.
  // Status changes through `POST .../publish`, the versions through any successful write.
  const statusAttr = new BaseEntityAttrDescriptor('status', FormControlType.DROPDOWN, 'Status', statusSelectables);
  statusAttr.disabled = true;

  const versionAttr = new BaseEntityAttrDescriptor('version', FormControlType.TEXT_BOX, 'Version');
  versionAttr.disabled = true;

  const publishedVersionAttr = new BaseEntityAttrDescriptor('publishedVersion', FormControlType.TEXT_BOX, 'Published Version');
  publishedVersionAttr.disabled = true;

  const updatedAtAttr = new BaseEntityAttrDescriptor('updatedAt', FormControlType.DATE, 'Updated At');
  updatedAtAttr.dateFormat = { ...DEFAULT_DATE_TIME_FORMAT };
  updatedAtAttr.disabled = true;

  // region theme — flattened out of `theme` by AppDefinitionMapper
  const materialThemeAttr = new BaseEntityAttrDescriptor('materialTheme', FormControlType.DROPDOWN, 'Material Theme', toSelectables(MATERIAL_THEMES));
  materialThemeAttr.hideInTable = true;

  const colorSchemeAttr = new BaseEntityAttrDescriptor('colorScheme', FormControlType.DROPDOWN, 'Color Scheme', toSelectables(COLOR_SCHEMES));
  colorSchemeAttr.hideInTable = true;

  const logoUrlAttr = new BaseEntityAttrDescriptor('logoUrl', FormControlType.TEXT_BOX, 'Logo Url');
  logoUrlAttr.placeholder = 'Tenant logo shown in the header region';
  logoUrlAttr.hideInTable = true;

  const faviconUrlAttr = new BaseEntityAttrDescriptor('faviconUrl', FormControlType.TEXT_BOX, 'Favicon Url');
  faviconUrlAttr.hideInTable = true;

  // An open key/value map by contract — keys are `--pp-*` token names, values any CSS color — so a
  // key/value editor is the only shape that can carry it without the form inventing a closed list.
  const tokenOverridesAttr = new BaseEntityAttrDescriptor('tokenOverrides', FormControlType.ADDITIONAL_PROPERTIES, 'Token Overrides');
  tokenOverridesAttr.hideInTable = true;
  // The tokens the backend accepts (PpThemeTokens), so a user picks one instead of knowing its name. Values stay free:
  // any CSS color, `#8a2be2` or `rebeccapurple`.
  tokenOverridesAttr.allowedProperties = THEME_TOKENS;
  // endregion

  // region layout — flattened out of `layout` by AppDefinitionMapper
  const presetAttr = new BaseEntityAttrDescriptor('preset', FormControlType.DROPDOWN, 'Layout Preset', toSelectables(LAYOUT_PRESETS));
  presetAttr.hideInTable = true;

  const sidenavModeAttr = new BaseEntityAttrDescriptor('sidenavMode', FormControlType.DROPDOWN, 'Sidenav Mode', toSelectables(SIDENAV_MODES));
  sidenavModeAttr.hideInTable = true;

  const contentMaxWidthAttr = new BaseEntityAttrDescriptor('contentMaxWidth', FormControlType.TEXT_BOX, 'Content Max Width');
  contentMaxWidthAttr.placeholder = 'CSS length, e.g. 1280px; empty means full width';
  contentMaxWidthAttr.hideInTable = true;

  const sidenavCollapsibleAttr = new BaseEntityAttrDescriptor('sidenavCollapsible', FormControlType.CHECKBOX, 'Sidenav Collapsible');
  sidenavCollapsibleAttr.hideInTable = true;

  const sidenavOpenByDefaultAttr = new BaseEntityAttrDescriptor('sidenavOpenByDefault', FormControlType.CHECKBOX, 'Sidenav Open By Default');
  sidenavOpenByDefaultAttr.hideInTable = true;
  // endregion

  // region nested graph — kept on the entity as-is by AppDefinitionMapper, so the full-replacement PUT preserves it
  // Containment, not association: the contract nests `RegionDefinition`, `RouteDefinition` and
  // `ModuleMount` inside the AppDefinition document, and none has an endpoint of its own, so the rows
  // travel inside this entity's payload and are saved with it. A `ModuleMount` is the exception that
  // proves it — the module it *names* is a separate aggregate with its own endpoints, but the mount
  // itself belongs to this app.
  const regionsAttr = new BaseEntityAttrDescriptor('regions', FormControlType.EMBEDDED_COMPONENTS, 'Regions');
  regionsAttr.linkedEntityType = APP_REGION_ENTITY_NAME;
  // A region has no `id` in the contract; `type` is what identifies it. See APP_REGION_ID_FIELD.
  regionsAttr.referenceIdField = APP_REGION_ID_FIELD;
  regionsAttr.hideInTable = true;

  // Flat by design: a route has no children, and the multi-segment paths of these rows are what the
  // shell derives Angular's nesting from at registration time.
  const routesAttr = new BaseEntityAttrDescriptor('routes', FormControlType.EMBEDDED_COMPONENTS, 'Routes');
  routesAttr.linkedEntityType = APP_ROUTE_ENTITY_NAME;
  routesAttr.referenceIdField = APP_ROUTE_ID_FIELD;
  routesAttr.hideInTable = true;

  const modulesAttr = new BaseEntityAttrDescriptor('modules', FormControlType.EMBEDDED_COMPONENTS, 'Modules');
  modulesAttr.linkedEntityType = APP_MODULE_MOUNT_ENTITY_NAME;
  modulesAttr.referenceIdField = APP_MODULE_MOUNT_ID_FIELD;
  modulesAttr.hideInTable = true;

  // Working contexts: entities the user selects once and works inside. A route opts in with `requiresContext`.
  const contextsAttr = new BaseEntityAttrDescriptor('contexts', FormControlType.EMBEDDED_COMPONENTS, 'Contexts');
  contextsAttr.linkedEntityType = APP_CONTEXT_ENTITY_NAME;
  contextsAttr.referenceIdField = APP_CONTEXT_ID_FIELD;
  contextsAttr.hideInTable = true;
  // endregion

  // The files the application brings along, named by widgets as app:<path>. Like the module's, not part of the saved
  // application: the section talks to the application's own asset endpoints.
  const assetsAttr = new AppAssetsAttrDescriptor();

  // The texts of the application's own pages, uploaded per language. Not part of the saved application either.
  const translationsAttr = new AppTranslationsAttrDescriptor();

  const identityRow = new FlexboxDescriptor([idAttr, nameAttr, translocoIdAttr], FlexDirection.ROW);
  identityRow.style = { 'column-gap': '10px' };
  const revisionRow = new FlexboxDescriptor([statusAttr, versionAttr, publishedVersionAttr, updatedAtAttr], FlexDirection.ROW);
  revisionRow.style = { 'column-gap': '10px' };
  const themeRow = new FlexboxDescriptor([materialThemeAttr, colorSchemeAttr], FlexDirection.ROW);
  themeRow.style = { 'column-gap': '10px' };
  const brandingRow = new FlexboxDescriptor([logoUrlAttr, faviconUrlAttr], FlexDirection.ROW);
  brandingRow.style = { 'column-gap': '10px' };
  const layoutRow = new FlexboxDescriptor([presetAttr, sidenavModeAttr, contentMaxWidthAttr], FlexDirection.ROW);
  layoutRow.style = { 'column-gap': '10px' };
  const sidenavRow = new FlexboxDescriptor([sidenavCollapsibleAttr, sidenavOpenByDefaultAttr], FlexDirection.ROW);
  sidenavRow.style = { 'column-gap': '10px' };
  const graphRow = new FlexboxDescriptor([regionsAttr, routesAttr, modulesAttr, contextsAttr], FlexDirection.ROW);
  graphRow.style = { 'column-gap': '10px' };

  const flexBoxContainer = new FlexboxDescriptor(
    [identityRow, revisionRow, descriptionAttr, themeRow, brandingRow, tokenOverridesAttr, layoutRow, sidenavRow, graphRow, translationsAttr, assetsAttr],
    FlexDirection.COLUMN,
  );
  flexBoxContainer.style = { 'row-gap': '5px', width: 'fit-content' };
  return [flexBoxContainer];
}

export function createAppDefinitionDescriptor(): BaseEntityDescriptor {
  // `titleKey`: the id is the link of the list, but the status bar names the application it is open on.
  return new BaseEntityDescriptor({ entityName: APP_DEFINITION_ENTITY_NAME, attrDescriptors: createAppDefinitionAttrDescriptors(), i18nScope: APP_DEFINITION_I18N_SCOPE, titleKey: 'name' });
}
