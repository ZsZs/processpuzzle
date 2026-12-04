import { WidgetRegistration } from '../widget-registry/widget-registry.token';
import { SidenavToggleComponent } from './sidenav-toggle.component';

export const SIDENAV_TOGGLE_WIDGET = 'sidenav-toggle';

export const SIDENAV_TOGGLE_WIDGET_REGISTRATION: WidgetRegistration = {
  type: SIDENAV_TOGGLE_WIDGET,
  component: SidenavToggleComponent,
  definition: {
    name: 'Sidenav toggle',
    translocoId: 'base_widget.sidenav_toggle.name',
    description: 'Shows application navigation as a dropdown on small screens when enabled and available; otherwise toggles the sidenav.',
    category: 'Navigation',
    icon: 'menu',
    propsSchema: {
      type: 'object',
      properties: {
        showMenuOnSmallScreen: {
          type: 'boolean',
          title: 'Show menu on small screens',
          description: 'When enabled, application navigation replaces the sidenav toggle on small screens. Defaults to on.',
          default: true,
        },
      },
      additionalProperties: false,
    },
  },
};
