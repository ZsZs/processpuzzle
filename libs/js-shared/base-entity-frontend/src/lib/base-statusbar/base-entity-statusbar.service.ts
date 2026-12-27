import { computed, inject, Injectable, Signal } from '@angular/core';
import { BaseFormNavigatorSingletonStore } from '../base-form-navigator/base-form-navigator.store';
import { WorkingContextService } from '../working-context/working-context.service';
import { BreadcrumbStrategy } from './breadcrumb.strategy';
import { ContextBreadcrumbService } from './context-breadcrumb.service';
import { EntityBreadcrumbService } from './entity-breadcrumb.service';

/**
 * The one place that decides which breadcrumb a page shows. The context breadcrumb needs a **request** for a context
 * object, which the form navigator holds: a URL like `race/<id>/lap/list` has the same shape whether it was reached
 * through such a request or by plain navigation, so the URL alone does not say.
 *
 * An application's own `ctx/<name>/<id>` routes are the exception: they exist only to select a context.
 */
@Injectable({ providedIn: 'root' })
export class BaseEntityStatusbarService {
  private readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly workingContext = inject(WorkingContextService);
  private readonly contextBreadcrumb = inject(ContextBreadcrumbService);
  private readonly entityBreadcrumb = inject(EntityBreadcrumbService);

  readonly breadcrumb: Signal<BreadcrumbStrategy> = computed(() => {
    const requested = this.formNavigator.routingRequest() !== undefined;
    const onContextRoute = this.workingContext.active().some((context) => !context.aggregate);
    return requested || onContextRoute ? this.contextBreadcrumb : this.entityBreadcrumb;
  });
}
