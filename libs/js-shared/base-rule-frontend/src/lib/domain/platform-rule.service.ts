import { Injectable } from '@angular/core';
import { BaseRuleMapper } from './base-rule.mapper';
import { BaseRuleService } from './base-rule.service';

/** The organization key the platform's own rules are stored under; see the backend's `PlatformRules`. */
export const PLATFORM_ORGANIZATION_KEY = '_global';

/**
 * The service root of the platform's rules, derived from an organization's: `<host>/organizations/<orgKey>` becomes
 * `<host>/organizations/_global`. Empty when the root does not have that shape — a host that serves rules from
 * somewhere else has no platform rules to read.
 */
export function platformRootOf(organizationRoot: string): string {
  const match = /^(.*\/organizations\/)[^/]+\/?$/.exec(organizationRoot ?? '');
  return match ? match[1] + PLATFORM_ORGANIZATION_KEY : '';
}

/**
 * Reads the rules of the platform — the conventions the designers apply to every organization's definitions — from the
 * same resource as an organization's own, under the reserved `_global` key. Every designer form loads them next to the
 * organization's rules; only ProcessPuzzle staff may write them, which the backend enforces.
 */
@Injectable({ providedIn: 'root' })
export class PlatformRuleService extends BaseRuleService {
  constructor(entityMapper: BaseRuleMapper) {
    super(entityMapper);
    this.baseUrl = platformRootOf(this.baseUrl);
  }

  /** Whether there is a place to read the platform's rules from. */
  isAvailable(): boolean {
    return this.baseUrl !== '';
  }
}

