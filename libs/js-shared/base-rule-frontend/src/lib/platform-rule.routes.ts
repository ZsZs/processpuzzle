import type { Provider } from '@angular/core';
import type { Routes } from '@angular/router';
import { ACTIVE_ENTITY_FACADE, BaseEntityContainerComponent, baseEntityRoutes, ENTITY_NAME_ROUTE_DATA_KEY, type BaseEntityFacadeRegistry } from '@processpuzzle/base-entity';
import { PLATFORM_RULE_ENTITY_NAME } from './domain/platform-rule.names';
import { PlatformRuleFacade } from './feature/platform-rule.facade';

/**
 * The screen on which ProcessPuzzle staff write the platform's rules — the conventions every designer applies to every
 * organization's definitions. Mounted by the platform administration application, behind its staff guard; the backend
 * refuses anyone but `platform-admin` regardless.
 *
 * The path segment is `snakeCaseName('Platform Rule')`, as for `BASE_RULE_ROUTES`, and `entityName` sits on the route that
 * contributes it. As for every authoring branch, the host has to spread `PLATFORM_RULE_FACADE_PROVIDERS` into its providers
 * and `PLATFORM_RULE_ENTITY_FACADES` into its `BASE_ENTITY_FACADE_REGISTRY`: a library cannot contribute to that token
 * without replacing it.
 */
export const PLATFORM_RULE_ROUTES: Routes = [
  {
    path: 'platform-rule',
    title: 'ProcessPuzzle Admin - Platform Rules',
    data: { icon: 'gavel', menuTitle: 'admin.platform-rules', [ENTITY_NAME_ROUTE_DATA_KEY]: PLATFORM_RULE_ENTITY_NAME },
    component: BaseEntityContainerComponent,
    providers: [{ provide: ACTIVE_ENTITY_FACADE, useExisting: PlatformRuleFacade }],
    children: baseEntityRoutes(),
  },
];

/** The facade to spread into the application's `providers`. */
export const PLATFORM_RULE_FACADE_PROVIDERS: Provider[] = [PlatformRuleFacade];

/** The same facade keyed by entity name, to spread into the application's `BASE_ENTITY_FACADE_REGISTRY` value. */
export const PLATFORM_RULE_ENTITY_FACADES: BaseEntityFacadeRegistry = {
  [PLATFORM_RULE_ENTITY_NAME]: PlatformRuleFacade,
};
