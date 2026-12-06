import { inject } from '@angular/core';
import { signalStore } from '@ngrx/signals';
import { withDevtools } from '@angular-architects/ngrx-toolkit';
import { BaseEntityContainerStore, BaseEntityStore, BaseEntityTabsStore } from '@processpuzzle/base-entity';
import { BaseRule } from './base-rule';
import { PlatformRuleService } from './platform-rule.service';

/** The stock CRUD store over the platform's rules, beside the organization's own `BaseRuleStore`. */
export const PlatformRuleStore = signalStore(
  { providedIn: 'root' },
  BaseEntityStore<BaseRule>(BaseRule, () => inject(PlatformRuleService)),
  BaseEntityTabsStore(),
  BaseEntityContainerStore(),
  withDevtools('PlatformRule'),
);
