import { Component, computed, inject, input } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { provideTranslocoScope, TranslocoDirective } from '@jsverse/transloco';
import { LayoutService } from '@processpuzzle/util';
import { APPLICATION_CONTEXT } from '../app-context/application-context';
import { NavMenuComponent } from '../nav-menu/nav-menu.component';
import { SIDENAV_CONTROL } from './sidenav-control';

/**
 * An application navigation dropdown on small screens and a sidenav toggle on larger ones — for the header or footer.
 * It reads navigation from {@link APPLICATION_CONTEXT} and talks to the nearest {@link SIDENAV_CONTROL}.
 */
@Component({
  selector: 'pp-sidenav-toggle',
  template: `
    @if (smallScreenMenu()) {
      <pp-nav-menu />
    } @else if (visible()) {
      <ng-container *transloco="let t; prefix: 'widgets.sidenav_toggle'">
        <button
          mat-icon-button
          type="button"
          test-id="sidenav-toggle"
          [attr.aria-label]="control?.opened() ? t('hide') : t('show')"
          [attr.aria-expanded]="control?.opened()"
          (click)="control?.toggle()"
        >
          <mat-icon>{{ control?.opened() ? 'menu_open' : 'menu' }}</mat-icon>
        </button>
      </ng-container>
    }
  `,
  imports: [MatIconButton, MatIcon, NavMenuComponent, TranslocoDirective],
  providers: [provideTranslocoScope({ scope: 'widgets', alias: 'widgets' })],
})
export class SidenavToggleComponent {
  /** Whether application navigation should replace the toggle on small screens. */
  readonly showMenuOnSmallScreen = input(true);
  protected readonly control = inject(SIDENAV_CONTROL, { optional: true });
  private readonly layout = inject(LayoutService);
  private readonly application = inject(APPLICATION_CONTEXT, { optional: true });
  protected readonly visible = computed(() => this.control?.available() ?? false);
  protected readonly smallScreenMenu = computed(
    () => this.showMenuOnSmallScreen() && this.layout.isSmallDevice() && (this.application?.navItems().length ?? 0) > 0,
  );
}
