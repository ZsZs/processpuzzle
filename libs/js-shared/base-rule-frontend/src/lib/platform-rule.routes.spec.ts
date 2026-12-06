import { describe, expect, it } from 'vitest';
import { ENTITY_NAME_ROUTE_DATA_KEY, snakeCaseName } from '@processpuzzle/base-entity';
import { PLATFORM_RULE_ENTITY_NAME } from './domain/platform-rule.names';
import { PlatformRuleFacade } from './feature/platform-rule.facade';
import { PLATFORM_RULE_ENTITY_FACADES, PLATFORM_RULE_FACADE_PROVIDERS, PLATFORM_RULE_ROUTES } from './platform-rule.routes';

describe('PLATFORM_RULE_ROUTES', () => {
  const [route] = PLATFORM_RULE_ROUTES;

  it('has the path segment the form navigator builds from the entity name', () => {
    expect(route.path).toBe(snakeCaseName(PLATFORM_RULE_ENTITY_NAME));
  });

  it('declares the entity name on the route that contributes the segment', () => {
    expect(route.data?.[ENTITY_NAME_ROUTE_DATA_KEY]).toBe(PLATFORM_RULE_ENTITY_NAME);
  });

  it('offers list and details screens', () => {
    expect(route.children?.map((child) => child.path)).toEqual(expect.arrayContaining(['list']));
  });

  it('gives the host its facade to provide and to register under the screen name', () => {
    expect(PLATFORM_RULE_FACADE_PROVIDERS).toEqual([PlatformRuleFacade]);
    expect(PLATFORM_RULE_ENTITY_FACADES).toEqual({ [PLATFORM_RULE_ENTITY_NAME]: PlatformRuleFacade });
  });
});
