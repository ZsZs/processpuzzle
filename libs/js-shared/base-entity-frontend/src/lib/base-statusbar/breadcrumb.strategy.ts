import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import type { ActiveWorkingContext } from '../working-context/working-context.service';

/** One step of the hierarchy as it is rendered: what to show, and what it is. */
export interface EntityCrumb {
  entityName: string;
  /** The crumb's text — the row's identifying value, or what stands in for it. */
  title: string;
  /** The entity's translated name, shown as the crumb's tooltip. */
  label: string;
  testId: string;
  /** Position of this crumb's level in the navigator's breadcrumb, which is what a click navigates to. */
  levelIndex: number;
}

/** A way of rendering the hierarchy of the current page. {@link BaseEntityStatusbarService} decides which one applies. */
export interface BreadcrumbStrategy {
  /** The context objects shown in front of the crumbs, each with its menu to switch or clear it. */
  contexts(): ActiveWorkingContext[];
  /** The entity crumbs, outermost first, for the status bar of `own`. */
  crumbs(own: BaseEntityDescriptor): EntityCrumb[];
}
