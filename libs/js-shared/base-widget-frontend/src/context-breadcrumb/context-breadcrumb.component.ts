import { Component } from '@angular/core';
import { WorkingContextCrumbsComponent } from '@processpuzzle/base-entity';

/**
 * The working context as a breadcrumb a page can place: the active contexts, each with its menu to switch, open or
 * clear it. It is the placeable form of {@link WorkingContextCrumbsComponent}, which an entity status bar and a shell
 * status bar render too.
 *
 * A widget has no inputs of its own — the contexts are the application's active ones — so the registration's props
 * schema is empty, as the widget contract requires.
 */
@Component({
  selector: 'pp-context-breadcrumb',
  imports: [WorkingContextCrumbsComponent],
  template: `<pp-working-context-crumbs />`,
  styles: [
    `
      :host {
        display: inline-flex;
        min-width: 0;
      }
    `,
  ],
})
export class ContextBreadcrumbComponent {}
