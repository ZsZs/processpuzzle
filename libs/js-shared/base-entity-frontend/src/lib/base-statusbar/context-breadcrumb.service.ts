import { inject, Injectable } from '@angular/core';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { BaseFormNavigatorSingletonStore } from '../base-form-navigator/base-form-navigator.store';
import { ActiveWorkingContext, WorkingContextService } from '../working-context/working-context.service';
import { BreadcrumbStrategy, EntityCrumb } from './breadcrumb.strategy';
import { EntityBreadcrumbService } from './entity-breadcrumb.service';

/**
 * The breadcrumb of a page reached through a request for context objects: the chosen objects come first, each with its
 * menu to switch or clear it, and the entities below them follow as plain crumbs.
 */
@Injectable({ providedIn: 'root' })
export class ContextBreadcrumbService implements BreadcrumbStrategy {
  private readonly entityBreadcrumb = inject(EntityBreadcrumbService);
  private readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly workingContext = inject(WorkingContextService);

  contexts(): ActiveWorkingContext[] {
    return this.workingContext.active();
  }

  /** The context objects the URL starts with are shown in front already, so they are not crumbs as well. */
  crumbs(own: BaseEntityDescriptor): EntityCrumb[] {
    const levels = this.formNavigator.breadcrumb();
    const firstOther = levels.findIndex((level) => level.workingContext === undefined);
    return this.entityBreadcrumb.crumbsFrom(own, firstOther < 0 ? levels.length : firstOther);
  }
}
