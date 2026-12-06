/**
 * The org-scoped service root a feature reads its endpoints from, by `BaseConfiguration` key.
 *
 * `RUNTIME_CONFIGURATION` is typed as a bare `object`, so the lookup is reflective — the same way
 * `ObjectStoreService` reads its own root. Falls back to `BACKEND_SERVICE_ROOT`, which is what
 * {@link BaseConfiguration.APP_SERVICE_ROOT} and its siblings document: the per-feature roots are
 * optional because one backend serves every feature today, and they exist so that a feature can move to
 * a host of its own without every caller changing.
 *
 * That fallback is why `THIRD_PARTY_ROOT` is a *required* key rather than an optional one. A third-party
 * source is not a feature of the platform, so it must never resolve through here; were it optional, a
 * deployment that left it out would silently read its json-server resources off the org-scoped platform
 * root and get 404s that look like a backend fault.
 *
 * Shared rather than duplicated because the fallback is a rule of the configuration contract, not of any
 * one caller: `TranslocoHttpLoader` reads a translations resource with it and `BaseEntityRestService` an
 * entity collection, and a second copy would be free to disagree with the first.
 *
 * Returns `''` when there is no configuration at all, so a caller can decide whether an absent root is a
 * reason to skip the request — which both callers do rather than issuing one against a relative URL.
 */
export function serviceRootOf(runtimeConfiguration: object | null | undefined, key: string): string {
  if (!runtimeConfiguration) return '';
  const baseConfiguration = Reflect.get(runtimeConfiguration, 'BASE_CONFIGURATION');
  if (!baseConfiguration) return '';
  return Reflect.get(baseConfiguration, key) ?? Reflect.get(baseConfiguration, 'BACKEND_SERVICE_ROOT') ?? '';
}

/** The organization key the platform's own definitions — its rules, for one — are stored under; see the backend's `PlatformRules`. */
export const PLATFORM_ORGANIZATION_KEY = '_global';

/**
 * The service root of the platform's own definitions, derived from an organization's: `<host>/organizations/<orgKey>`
 * becomes `<host>/organizations/_global`. Empty when the root does not have that shape — a host that serves from
 * somewhere else has no platform definitions to reach.
 */
export function platformRootOf(organizationRoot: string): string {
  const match = /^(.*\/organizations\/)[^/]+\/?$/.exec(organizationRoot ?? '');
  return match ? match[1] + PLATFORM_ORGANIZATION_KEY : '';
}
