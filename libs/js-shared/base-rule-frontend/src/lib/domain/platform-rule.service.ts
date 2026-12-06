import { Injectable } from '@angular/core';
import { PLATFORM_ORGANIZATION_KEY, platformRootOf } from '@processpuzzle/util';
import { BaseRuleMapper } from './base-rule.mapper';
import { BaseRuleService } from './base-rule.service';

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

export { PLATFORM_ORGANIZATION_KEY, platformRootOf };
