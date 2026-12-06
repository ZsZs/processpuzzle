import { inject, Injectable, Type } from '@angular/core';
import { BaseEntityDescriptor, BaseEntityFacade } from '@processpuzzle/base-entity';
import { BaseRule } from '../domain/base-rule';
import { BaseRuleMapper } from '../domain/base-rule.mapper';
import { createBaseRuleDescriptor } from '../domain/base-rule.descriptors';
import { PLATFORM_RULE_ENTITY_NAME } from '../domain/platform-rule.names';
import { PlatformRuleService } from '../domain/platform-rule.service';
import { PlatformRuleStore } from '../domain/platform-rule.store';
import { RuleContextOptions } from '../domain/rule-context-options.service';

/** The routable list and form of the platform's rules: an organization's rule screen, over the `_global` rules. */
@Injectable()
export class PlatformRuleFacade extends BaseEntityFacade<BaseRule> {
  readonly entityType = BaseRule;

  private readonly mapperRef = inject(BaseRuleMapper);
  private readonly serviceRef = inject(PlatformRuleService);
  private readonly contextOptions = inject(RuleContextOptions);

  protected override createMapper() {
    return this.mapperRef;
  }

  protected override createService() {
    return this.serviceRef;
  }

  protected override createStoreClass(): Type<unknown> {
    return PlatformRuleStore;
  }

  protected override createDescriptor(): BaseEntityDescriptor {
    return createBaseRuleDescriptor(() => this.contextOptions.options(), PLATFORM_RULE_ENTITY_NAME);
  }
}
