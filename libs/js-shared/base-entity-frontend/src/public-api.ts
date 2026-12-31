// Public API Surface of @processpuzzle/base-entity

export { AbstractAttrDescriptor, FormControlType } from './lib/base-entity/abstact-attr.descriptor';
export { ArtifactComponent } from './lib/base-form/artifact/artifact.component';
export { AvatarComponent } from './lib/base-form/avatar/avatar.component';
export { StaticImageComponent } from './lib/base-form/static-image/static-image.component';
export type { ArtifactAttr } from './lib/base-form/artifact/artifact-attr';
export { ObjectStoreService } from './lib/object-store/object-store.service';
export type { ObjectUriResponse } from './lib/object-store/object-store.service';
export { BaseEntityContainerComponent } from './lib/base-entity-container.component';
export { BaseEntityContainerStore } from './lib/base-entity-container.store'; // With @angular/build:ng-packagr executor causes a problem
export { BaseEntityRestService } from './lib/base-entity-service/base-entity-rest.service'; // With @angular/build:ng-packagr executor causes a problem
export type { BaseEntity, PersistedBaseEntity, PersistedEntity } from './lib/base-entity/base-entity';
export { BaseEntityAttrDescriptor, type AllowedProperty, type Selectable, type SelectablesInput, type ValueEditor } from './lib/base-entity/base-entity-attr.descriptor';
export { toSelectables } from './lib/base-entity/selectables';
export {
  isBoundedByMaxOccurs,
  isMultiValued,
  MULTIPLICITIES,
  type Multiplicity,
  type MultiplicityHolder,
  upperBound,
} from './lib/base-entity/multiplicity';
export { BaseEntityFormComponent } from './lib/base-form/base-entity-form.component';
export { REALM_ROLE_SUGGESTIONS, TAG_SUGGESTION_SOURCES, type TagSuggestionSource } from './lib/base-form/tags/tag-suggestions';
export { BaseFormControlComponent } from './lib/base-form/base-form-control.component';
export { BaseEntityFormBuilder } from './lib/base-form/base-entity-form.builder';
export { ComponentsListComponent } from './lib/base-form/components/components-list.component';
export { EmbeddedComponentsListComponent } from './lib/base-form/embedded-components/embedded-components-list.component';
export { EmbeddedComponentRefComponent } from './lib/base-form/embedded-components/embedded-component-ref.component';
export { EmbeddedListComponent } from './lib/base-form/embedded-list/embedded-list.component';
export { EmbeddedObjectComponent } from './lib/base-form/embedded-object/embedded-object.component';
export { ForeignKeyComponent } from './lib/base-form/foreign-key/foreign-key.component';
export { RelatedEntitiesListComponent } from './lib/base-form/related-entities/related-entities-list.component';
export { CommentsComponent } from './lib/base-form/comments/comments.component';
export { commentsOf, type EntityComment } from './lib/base-form/comments/entity-comment';
export { EntityUserContext } from './lib/base-entity-user/entity-user.context';
export { AddressComponent } from './lib/base-form/address/address.component';
export { addressOf, geoPointOf, isAddressEmpty, type GeoPoint, type LocationSource, type PostalAddress } from './lib/base-form/address/postal-address';
export { addressFormatOf, formatAddress, type AddressFormat } from './lib/base-form/address/address-formats';
export { AddressPipe } from './lib/base-form/address/address.pipe';
export { AddressGeocoder } from './lib/base-form/address/address-geocoder';
export { COUNTRY_CODES, countryName, countryOptions } from './lib/base-form/address/countries';
export { LinkComponent, openableUrl } from './lib/base-form/link/link.component';
export { GeoLocationComponent } from './lib/base-form/geo-location/geo-location.component';
export { TrackingComponent } from './lib/base-form/tracking/tracking.component';
export { TRACK_FIX_SOURCE, TRACK_POINT_SINK, type TrackFixSource, type TrackPointSink } from './lib/base-form/tracking/track-point-sink';
export { TrackPositionBuffer, type TrackFix } from './lib/base-form/tracking/track-position-buffer';
export { formatGeoLocation, geoLocationOf, type GeoLocation } from './lib/base-form/geo-location/geo-location';
export { GeoLocationPipe } from './lib/base-form/geo-location/geo-location.pipe';
export { QuantityComponent } from './lib/base-form/fundamental-types/quantity.component';
export { MoneyComponent } from './lib/base-form/fundamental-types/money.component';
export { DimensionsComponent } from './lib/base-form/fundamental-types/dimensions.component';
export { DimensionsPipe, MeasurePipe, MoneyPipe, QuantityPipe } from './lib/base-form/fundamental-types/measure.pipes';
export { formatDimensions, formatMeasure, formatMoney, formatQuantity, useDisplayCatalog } from './lib/base-form/fundamental-types/measure-format';
export { dimensionsOf, moneyOf, quantityOf } from './lib/base-form/fundamental-types/measure-values';
export { UNIT_CATALOG } from './lib/base-form/fundamental-types/unit-catalog.token';
export { catalogOf, OrganizationUnitCatalog } from './lib/base-form/fundamental-types/organization-unit-catalog';
export { OrganizationUnitService, type OrganizationUnit } from './lib/base-form/fundamental-types/organization-unit.service';
export { ExchangeRateService, type ExchangeRateRecord } from './lib/base-form/fundamental-types/exchange-rate.service';
export { OrganizationExchangeRates, tableOf } from './lib/base-form/fundamental-types/organization-exchange-rates';
export { GeoLocator, GeoLocatorFailure, type GeoLocatorError } from './lib/base-form/geo-location/geo-locator';
export { DEFAULT_MAP_PROVIDER, MAP_PROVIDERS, googleMapsUrl, mapEmbedUrl, type MapProvider } from './lib/base-form/address/address-map';
// The rich text editor every feature edits Tiptap JSON with — comments here, a document's TEXT blocks in base-document.
export { EMPTY_RICH_TEXT, isRichTextEmpty, RichTextEditorComponent, type RichTextContent } from './lib/rich-text/rich-text-editor.component';
export { RichTextToolbarComponent } from './lib/rich-text/rich-text-toolbar.component';
export { BaseEntityDescriptor, type BaseEntityDescriptorOptions, type EntityTabDescriptor } from './lib/base-entity/base-entity.descriptor';
export { EntityLabelPipe, translateLabel } from './lib/i18n/entity-label.pipe';
export { DateFormatPipe } from './lib/i18n/date-format.pipe';
export {
  DATE_STYLES,
  DEFAULT_DATE_FORMAT,
  DEFAULT_DATE_TIME_FORMAT,
  effectiveDateFormat,
  formatDateValue,
  intlOptionsOf,
  TIME_STYLES,
  type DateFormat,
  type DateStyle,
  type TimeStyle,
} from './lib/base-entity/date-format';
export { LocaleDateAdapter, provideLocaleDateAdapter } from './lib/base-form/datepicker/locale-date.adapter';
export { BaseEntityListComponent, BASE_LIST_DESCRIPTORS } from './lib/base-list/base-entity-list.component';
export type { BaseEntityLoadResponse, BaseEntityQueryCondition, FilterCondition, FilterOperator, OrderByCondition } from './lib/base-entity-service/base-entity-load-response';
export { OrderByDirection } from './lib/base-entity-service/base-entity-load-response';
export { SimpleEntityMapper, getEnumKeyByValue, getEnumValueByKey } from './lib/base-entity.mapper';
export type { BaseEntityMapper } from './lib/base-entity.mapper';
export { BaseEntityFacade } from './lib/base-entity-facade/base-entity-facade';
export { ACTIVE_ENTITY_FACADE } from './lib/base-entity-facade/active-entity-facade.token';
export { BaseEntityTabsStore } from './lib/base-tabs/base-entity-tabs.store';
export { BASE_ENTITY_SERVICE } from './lib/base-entity-service/base-entity.service';
export { BASE_ENTITY_STORE, BaseEntityStore } from './lib/base-entity-store/base-entity.store';
export { BASE_ENTITY_FACADE_REGISTRY, type BaseEntityFacadeRegistry, EntityRegistryComponent } from './lib/base-entity-facade/base-entity-facade-registry';
export { BaseEntityDescriptorRegistry } from './lib/base-entity-facade/base-entity-descriptor.registry';

// The metadata layer: an entity type declared as a `BaseEntityDefinition` row rather than as a class with a
// facade beside it. `EntityScreenResolver` is what a run-time shell asks; the rest is exported for the
// designer, which edits the definitions this reads.
export type { DynamicEntity, EntityDefinitionStatus, EntityValueKind } from './lib/base-entity-definition/entity-definition';
// Value exports, not type-only: the two are classes because `BaseEntityStore.createEntity()` mints the blank
// row an `Add` opens a form on, and a facade names its `entityType`. See the module comment.
export { EntityAttributeDefinition, EntityDefinition, ENTITY_DEFINITION_STATUSES, ENTITY_FORM_CONTROL_TYPES, ENTITY_VALUE_KINDS } from './lib/base-entity-definition/entity-definition';
export { ENTITY_SERVICE_ROOT_KEY, EntityDefinitionService } from './lib/base-entity-definition/entity-definition.service';
export { EntityDefinitionRegistry } from './lib/base-entity-definition/entity-definition.registry';
export { controlTypeOf, descriptorOf, referenceIdFieldOf, type DefinitionLookup } from './lib/base-entity-definition/dynamic-entity.descriptor';
export { DynamicEntityMapper } from './lib/base-entity-definition/dynamic-entity.mapper';
export { DynamicEntityService } from './lib/base-entity-definition/dynamic-entity.service';
export { DynamicEmbeddedEntityFacade, DynamicEntityFacade, dynamicEntityTypeOf } from './lib/base-entity-definition/dynamic-entity.facade';
export { DynamicEntityRegistry, type ResolvedDynamicEntity } from './lib/base-entity-definition/dynamic-entity.registry';
export { ENTITY_PREVIEW_READ_ONLY, EntityPreviewMode } from './lib/base-entity-definition/entity-preview-mode';

// Mounting an entity's generated screens at a route — List and Details with the tabs, toolbar and status bar.
// The seam a host application uses, whether its entities are compiled in or defined as metadata: base-app is
// one caller of this, not a prerequisite for it.
export { EntityScreenResolver, type EntityScreens } from './lib/base-entity-screens/entity-screens.resolver';
export { ENTITY_TAB_CONTRIBUTORS, type EntityTabContributor } from './lib/base-entity-screens/entity-tab-contributor';
export { ENTITY_STATE_CONTROL, pendingEntityStateTransitionOf, type EntityStateControl, type PendingEntityStateTransition } from './lib/base-form/state/entity-state-control';
export { ENTITY_CALCULATED_CONTROL, type EntityCalculatedControl } from './lib/base-form/calculated/entity-calculated-control';
export { ENTITY_READ_ONLY_ATTRIBUTES, type EntityReadOnlyAttributes } from './lib/base-form/read-only/entity-read-only-attributes';
export { ENTITY_REFERENCE_CONTROLS, type EntityReferenceControl } from './lib/base-form/reference/entity-reference-control';
export { entityScreenRoute, type EntityScreenRouteOptions } from './lib/base-entity-screens/entity-screen-routes';
export { BaseEntityScreensComponent, ENTITY_DESCRIPTOR_ROUTE_DATA_KEY, REQUESTED_ENTITY_ROUTE_DATA_KEY } from './lib/base-entity-screens/entity-screens.component';
export { EmbeddedEntityFacade } from './lib/base-entity-facade/embedded-entity.facade';
export { EmbeddedEntityService } from './lib/base-entity-service/embedded-entity.service';
export { EmbeddedAggregateAccessor, type ResolvedEmbeddedAggregate } from './lib/base-entity-embedded/embedded-aggregate.accessor';
export { embeddedAggregateGuard } from './lib/base-entity-embedded/embedded-aggregate.guard';
export { EmbeddedEntityHostComponent } from './lib/base-entity-embedded/embedded-entity-host.component';
export type { EmbeddedBreadcrumbLevel, EmbeddedRouteContext, EmbeddedRouteLevel } from './lib/base-entity-embedded/embedded-route-context';
export type { EmbeddedPath, EmbeddedPathStep, EmbeddedRow } from './lib/base-entity-embedded/embedded-aggregate';
export { BaseFormHostDirective } from './lib/base-form/base-form-host.directive';
export { BaseFormNavigatorSingletonStore, BaseFormNavigatorStore, RouteSegments, snakeCaseName, type NavigationState } from './lib/base-form-navigator/base-form-navigator.store';
export { routingRequestGuard } from './lib/base-form-navigator/routing-request.guard';
export { NavigatorCommand, type NavigationPayload } from './lib/base-form-navigator/navigation-payload';
export { EntityRouteRegistry, ENTITY_NAME_ROUTE_DATA_KEY, EMBEDDED_ENTITY_ROUTE_DATA_KEY, TAB_ENTITY_ROUTE_DATA_KEY } from './lib/base-form-navigator/entity-route.registry';
export { provideEntityRouteRegistry } from './lib/base-form-navigator/entity-route-registry.providers';
export { FlexboxDescriptor, FlexDirection } from './lib/base-entity/flexboxDescriptor';
export { Entity, type EntityOptions, getEntityOptions, Id, getEntityIds } from './lib/base-entity/decorators/entity.decorator';
export { BASE_ENTITY_ROUTES, baseEntityRoutes, type EmbeddedChildRoute } from './lib/base-entity.routes'; // With @angular/build:ng-packagr executor causes a problem
// Exported so a feature contributing an `EntityTabDescriptor` with `canMatch` can name the route parameter
// this library puts in the path, rather than restating the literal `'entityId'` and drifting from it.
export { BaseUrlSegments } from './lib/base-form-navigator/base-url-segments';
export { RULE_ENGINE, type EvaluatableRule, type RuleEngine, type RuleEvaluationResult, type RuleSeverity } from './lib/rule-engine/rule-engine';
export { RuleViolationsSingletonStore } from './lib/rule-engine/rule-violations.store';
export type { LookupTable } from './lib/base-form/lookup/lookup-table';
export { AI_ASSIST_CLIENT, type AiAssistClient, type AiAssistConfig, type AiAssistIssue, type AiAssistRequest, type AiAssistResult } from './lib/base-form/ai-assist/ai-assist';
export { AiAssistButtonComponent } from './lib/base-form/ai-assist/ai-assist-button.component';
export { unsavedChangesGuard, type HasUnsavedChanges } from './lib/base-form/unsaved-changes/unsaved-changes.guard';
export { UnsavedChangesRegistry } from './lib/base-form/unsaved-changes/unsaved-changes.registry';
export { PdfExportService } from './lib/pdf-service/pdf-export.service';
export type { PdfColumnDefinition, PdfExportOptions, PdfExportResult } from './lib/pdf-service/pdf-export.types';
export { entityDescriptorToPdfColumns } from './lib/pdf-service/entity-descriptor-to-pdf-columns';
export { PdfExportOptionsDialog, type PdfExportDialogResult } from './lib/pdf-service/pdf-export-options.dialog';
export { BASE_ENTITY_TRANSLATION_SOURCE, BASE_ENTITY_TRANSLOCO_SCOPE, ENTITY_ATTRIBUTE_I18N_SCOPE, ENTITY_DEFINITION_I18N_SCOPE } from './lib/i18n/base-entity.i18n';

// The authoring branch of the knowledge layer: the CRUD screens with which a tenant *declares* its entity
// types, mounted by the designer at `/design/entities`. The counterpart of the metadata layer above — that
// one reads a definition and synthesizes screens from it, this one writes the definition.
export { BASE_ENTITY_AUTHORING_ROUTES } from './lib/base-entity-authoring/base-entity-authoring.routes';
export { BASE_ENTITY_AUTHORING_ENTITY_FACADES, BASE_ENTITY_AUTHORING_FACADE_PROVIDERS } from './lib/base-entity-authoring/base-entity-authoring.providers';
export { ENTITY_ATTRIBUTE_ENTITY_NAME, ENTITY_DEFINITION_ENTITY_NAME, EXCHANGE_RATE_ENTITY_NAME, ORGANIZATION_UNIT_ENTITY_NAME } from './lib/base-entity-authoring/entity-authoring-names';
export { createEntityDefinitionDescriptor } from './lib/base-entity-authoring/entity-definition.descriptors';
export { createEntityAttributeDescriptor, ENTITY_ATTRIBUTE_ID_FIELD } from './lib/base-entity-authoring/entity-attribute.descriptors';
export { EntityDefinitionMapper } from './lib/base-entity-authoring/entity-definition.mapper';
export { EntityDefinitionAuthoringService } from './lib/base-entity-authoring/entity-definition-authoring.service';
export { EntityDefinitionStore } from './lib/base-entity-authoring/entity-definition.store';
export { EntityAttributeFacade, EntityDefinitionFacade } from './lib/base-entity-authoring/entity-definition.facade';
export { OrganizationUnitFacade } from './lib/base-entity-authoring/organization-unit.facade';
export { ExchangeRateEntryFacade } from './lib/base-entity-authoring/exchange-rate-entry.facade';
export { ExchangeRateEntry } from './lib/base-entity-authoring/exchange-rate-entry';
export { OrganizationUnitRecord, type OrganizationUnitStatus } from './lib/base-entity-authoring/organization-unit';
export { EntityDefinitionContainerComponent } from './lib/base-entity-authoring/entity-definition-container.component';
export { provideWorkingContexts, WORKING_CONTEXT_DEFINITIONS, DEFAULT_RECENT_CONTEXTS, type WorkingContextDefinition, type WorkingContextDisplay, type WorkingContextPicker, type WorkingContextPersistence } from './lib/working-context/working-context.definition';
export { WorkingContextService, type ActiveWorkingContext } from './lib/working-context/working-context.service';
export { workingContextRoutes, workingContextGuard, restoreWorkingContextGuard, type WorkingContextAggregate } from './lib/working-context/working-context.routes';
export { UNKNOWN_CONTEXT_OBJECT_ID, WORKING_CONTEXT_SEGMENT, WORKING_CONTEXT_ROUTE_DATA_KEY, WORKING_CONTEXT_ID_PARAM, CONTEXT_OBJECTS_ROUTE_DATA_KEY, readWorkingContextLevels, type WorkingContextRouteLevel } from './lib/working-context/working-context.url';
export { contextObjectsGuard } from './lib/working-context/context-objects.guard';
export { WorkingContextPickerComponent } from './lib/working-context/working-context-picker.component';
export { WorkingContextEmptyStateComponent } from './lib/working-context/working-context-empty-state.component';
export { WorkingContextPickerDialog, WORKING_CONTEXT_DRAWER_CONFIG, type WorkingContextPickerDialogData } from './lib/working-context/working-context-picker.dialog';
export { WorkingContextCrumbsComponent } from './lib/working-context/working-context-crumbs.component';
export { WorkingContextStatusbarComponent } from './lib/working-context/working-context-statusbar.component';
export { EmbeddedCollectionService, mergePatch, type CollectionItem, type CollectionRead } from './lib/working-context/embedded-collection.service';
export { ContextCollectionComponent, CONTEXT_COLLECTION_CONTEXT_KEY, CONTEXT_COLLECTION_PATH_KEY, CONTEXT_COLLECTION_ENTITY_KEY } from './lib/working-context/context-collection.component';
export { ENTITY_STATE_ACTIONS, type EntityStateActions, type EntityStateFireResult, type EntityStateSnapshot, type EntityStateTransition } from './lib/working-context/entity-state-actions';
export { WorkingContextActionsComponent } from './lib/working-context/working-context-actions.component';
export { EntityModelReferenceContributor, provideEntityModelReferences } from './lib/model-reference/entity-model-reference.contributor';
