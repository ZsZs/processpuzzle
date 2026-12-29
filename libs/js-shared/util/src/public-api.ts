// Public API Surface of @processpuzzle/util

export type { BaseConfiguration } from './lib/runtime-configuration/base-configuration';
export { CONFIGURATION_APP_INITIALIZER, CONFIGURATION_OPTIONS, CONFIGURATION_TYPE, RUNTIME_CONFIGURATION } from './lib/runtime-configuration/configuration.injection-tokens';
export type { ConfigurationOptions } from './lib/runtime-configuration/configuration.options';
export { centralHttpErrorInterceptor, EXPECTED_ERROR_IDS, EXPECTED_ERROR_STATUSES } from './lib/error-handler/central-http-error.interceptor';
export { ConfigurationService } from './lib/runtime-configuration/configuration.service';
export { PLATFORM_ORGANIZATION_KEY, platformRootOf, serviceRootOf } from './lib/runtime-configuration/service-root';
export { CentralErrorHandler } from './lib/error-handler/central-error-handler';
export * from './lib/error-snackbar/error-snackbar.component';
export { ErrorSnackbarService, provideErrorSnackbar } from './lib/error-snackbar/error-snackbar.service';
export { BannerComponent } from './lib/banner/banner.component';
export type { BannerMessage } from './lib/banner/banner-message';
export { BannerService } from './lib/banner/banner.service';
export { ERROR_MESSAGE_REPORTER } from './lib/error-handler/error-message-reporter';
export type { ErrorMessageReporter } from './lib/error-handler/error-message-reporter';
export { formatHttpError, httpErrorBodyMessage, httpErrorId, httpErrorMessage, isErrorResponse } from './lib/error-handler/error-response';
export type { ErrorResponse } from './lib/error-handler/error-response';
export { getEnvironment } from './lib/runtime-configuration/get-environment';
export { LayoutService } from './lib/layout-service/layout.service';
export type { LanguageConfig, LanguageDefinition } from './lib/transloco/language-config';
export { injectActiveLang } from './lib/transloco/active-lang';
export { LocaleUrlSerializer } from './lib/transloco/locale-url-serializer';
export { splitLocaleFromUrl, withLocale } from './lib/transloco/locale-url';
export type { LocalizedUrl } from './lib/transloco/locale-url';
export type { LoggingConfiguration } from './lib/logging/logging.service';
export { NGXLogger, NgxLoggerLevel } from 'ngx-logger';
export type { INGXLoggerConfig } from 'ngx-logger';
export { provideCentralErrorHandler } from './lib/error-handler/provide-central-error-handler';
export { provideLocaleRouting } from './lib/transloco/provide-locale-routing';
export { provideLogger, provideLoggingService } from './lib/logging/provide-logging.service';
export { ColorSwatchComponent, swatchColor } from './lib/color-swatch/color-swatch.component';
export { NavigateBackComponent } from './lib/navigate-back/navigate-back.component';
export { NavigateBackService } from './lib/navigate-back/navigate-back.service';
export { SessionUser } from './lib/session-user/session-user';
export { provideTranslocoService } from './lib/transloco/provide-transloco.service';
export { TranslocoHttpLoader } from './lib/transloco/transloco.loader';
export { DEFAULT_TRANSLATION_SOURCE, TRANSLATION_SOURCE_REGISTRY, translationSourceOf, type TranslationSource } from './lib/transloco/translation-source';
export { DESIGN_ROUTE_PREFIX } from './lib/design-route-prefix';
export { TASK_DASHBOARD_ROUTE } from './lib/task-dashboard-route';
export { DEFINITION_READ, DEFINITION_REVISION, definitionRead, definitionRevisionInterceptor, type DefinitionRevision, type ReleaseState } from './lib/definition-revision';
export { Stack } from './lib/stack';
export { SubstringPipe } from './lib/substring.pipe';
export { wildcardTextMatcher } from './lib/wildcard-text-matcher';
export { FundamentalTypeError, type FundamentalTypeErrorReason } from './lib/fundamental-types/fundamental-type.error';
export { decimalText, toDecimal, type DecimalInput } from './lib/fundamental-types/decimal';
export {
  STANDARD_UNIT_CATALOG,
  type ExtraUnitData,
  UnitCatalog,
  type CurrencyDefinition,
  type QuantityKindData,
  type QuantityKindDefinition,
  type UnitCatalogData,
  type UnitData,
  type UnitDefinition,
} from './lib/fundamental-types/unit-catalog';
export {
  addQuantities,
  compareQuantities,
  convertQuantity,
  divideQuantity,
  multiplyQuantity,
  parseQuantity,
  quantityBaseAmount,
  roundQuantity,
  subtractQuantities,
  type QuantityValue,
} from './lib/fundamental-types/quantity';
export { convertMoney, ExchangeRates, isoDateOf, type ExchangeRateData } from './lib/fundamental-types/exchange-rates';
export { addMoney, compareMoney, divideMoney, multiplyMoney, parseMoney, roundMoney, subtractMoney, type MoneyValue } from './lib/fundamental-types/money';
export { convertDimensions, dimensionsArea, dimensionsVolume, type DimensionsValue } from './lib/fundamental-types/dimensions';
export { sumMeasures } from './lib/fundamental-types/measure-display';
export { isoDurationToQuantity, quantityToIsoDuration } from './lib/fundamental-types/iso-duration';
export {
  APP_ASSET_CONTEXT,
  APP_ASSET_SCHEME,
  appAssetPathOf,
  MODULE_ASSET_CONTEXT,
  MODULE_ASSET_SCHEME,
  moduleAssetPathOf,
  moduleAssetUrl,
  resolveAssetLink,
} from './lib/module-asset/module-asset-context';
export type { AppAssetContext, ModuleAssetContext } from './lib/module-asset/module-asset-context';
export { MODEL_ELEMENT_KINDS, MODEL_REFERENCE_CONTRIBUTORS, modelElementId, readAllPages } from './lib/model-reference/model-reference';
export type { ModelReferenceContributor, ModelReferenceEdge, ModelReferenceEnd, ModelReferenceNode, ModelReferences } from './lib/model-reference/model-reference';
