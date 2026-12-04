import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { setUpTranslocoTestBed } from '@processpuzzle/test-util';
import { LayoutService } from '@processpuzzle/util';
import { describe, expect, it, vi } from 'vitest';
import { APPLICATION_CONTEXT, NavMenuItem } from '../app-context/application-context';
import { testApplicationContext } from '../app-context/test-application-context';
import widgetsEn from '../assets/i18n/widgets/en.json';
import { SIDENAV_CONTROL, SidenavControl } from './sidenav-control';
import { SidenavToggleComponent } from './sidenav-toggle.component';

describe('SidenavToggleComponent', () => {
  async function render(control?: SidenavControl, small = false, navItems: NavMenuItem[] = [], showMenuOnSmallScreen = true) {
    const { fixture } = await setUpTranslocoTestBed(
      SidenavToggleComponent,
      { scope: 'widgets', translations: { en: {}, 'widgets/en': widgetsEn } },
      {
        providers: [
          provideRouter([]),
          { provide: LayoutService, useValue: { isSmallDevice: signal(small) } },
          { provide: APPLICATION_CONTEXT, useValue: testApplicationContext({ navItems }) },
          ...(control ? [{ provide: SIDENAV_CONTROL, useValue: control }] : []),
        ],
      },
    );
    fixture.componentRef.setInput('showMenuOnSmallScreen', showMenuOnSmallScreen);
    fixture.detectChanges();
    return fixture;
  }

  it('renders nothing without a sidenav control', async () => {
    expect((await render()).nativeElement.querySelector('button')).toBeNull();
  });

  it('renders nothing when the application has no sidenav', async () => {
    const control = { available: signal(false), opened: signal(true), toggle: vi.fn() };
    expect((await render(control)).nativeElement.querySelector('button')).toBeNull();
  });

  it('toggles the sidenav and labels the action', async () => {
    const control = { available: signal(true), opened: signal(true), toggle: vi.fn() };
    const fixture = await render(control);
    const button = fixture.nativeElement.querySelector('[test-id="sidenav-toggle"]') as HTMLButtonElement;

    expect(button.getAttribute('aria-label')).toBe(widgetsEn.sidenav_toggle.hide);
    button.click();
    expect(control.toggle).toHaveBeenCalledOnce();
  });

  it('shows the application navigation menu on a small screen instead of toggling the sidenav', async () => {
    const control = { available: signal(false), opened: signal(false), toggle: vi.fn() };
    const fixture = await render(control, true, [{ id: 'home', label: 'Home', routePath: '/home' }]);
    const menuButton = fixture.nativeElement.querySelector('[data-testid="nav-menu-button"]') as HTMLButtonElement;

    expect(menuButton).not.toBeNull();
    menuButton.click();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(document.querySelector('[data-testid="nav-menu-home"]')).not.toBeNull();
    expect(control.toggle).not.toHaveBeenCalled();
  });

  it('keeps the sidenav toggle on a small screen when no application navigation is available', async () => {
    const control = { available: signal(true), opened: signal(false), toggle: vi.fn() };
    const fixture = await render(control, true);

    expect(fixture.nativeElement.querySelector('[test-id="sidenav-toggle"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="nav-menu-button"]')).toBeNull();
  });

  it('can keep the sidenav toggle on a small screen when application navigation exists', async () => {
    const control = { available: signal(true), opened: signal(false), toggle: vi.fn() };
    const fixture = await render(control, true, [{ id: 'home', label: 'Home', routePath: '/home' }], false);

    expect(fixture.nativeElement.querySelector('[test-id="sidenav-toggle"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="nav-menu-button"]')).toBeNull();
  });
});
