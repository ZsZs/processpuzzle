import { Routes } from '@angular/router';
import { PlatformReleasePanelComponent } from './release/platform-release-panel.component';

/**
 * The release of the platform's own rules, for the platform administration application, behind its staff guard; the
 * backend refuses anyone but `platform-admin` regardless. Beside `PLATFORM_RULE_ROUTES`, which writes the drafts this
 * publishes.
 */
export const PLATFORM_RELEASE_ROUTES: Routes = [
  {
    path: 'platform-release',
    title: 'ProcessPuzzle Admin - Release Platform Rules',
    data: { icon: 'rocket_launch', menuTitle: 'admin.platform-release' },
    component: PlatformReleasePanelComponent,
  },
];
