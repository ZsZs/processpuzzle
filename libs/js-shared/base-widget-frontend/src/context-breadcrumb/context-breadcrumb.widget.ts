import { WidgetRegistration } from '../widget-registry/widget-registry.token';
import { ContextBreadcrumbComponent } from './context-breadcrumb.component';

export const CONTEXT_BREADCRUMB_WIDGET = 'context-breadcrumb';

/**
 * The seed catalogue carries a copy of this definition (`processpuzzle-testbed-widgets.yaml`); the widget contract
 * spec keeps the two equal.
 */
export const CONTEXT_BREADCRUMB_WIDGET_REGISTRATION: WidgetRegistration = {
  type: CONTEXT_BREADCRUMB_WIDGET,
  component: ContextBreadcrumbComponent,
  definition: {
    name: 'Context breadcrumb',
    translocoId: 'base_widget.context_breadcrumb.name',
    description: 'The working context as a breadcrumb. Each active context has a menu to switch it, open its entity or clear it.',
    category: 'Navigation',
    icon: 'account_tree',
    propsSchema: {
      type: 'object',
      properties: {},
      additionalProperties: false,
    },
  },
};
