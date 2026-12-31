import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it } from 'vitest';
import { NavItem } from '../../domain/app-definition';
import { activeNavPath, RegionNavComponent, toNavRows } from './region-nav.component';

const RACE_NAV_ITEMS: NavItem[] = [
  { id: 'plan', label: 'Plan Race', routePath: 'plan-race', children: [{ id: 'races', label: 'Races', routePath: 'plan-race/races' }] },
  { id: 'conduct', label: 'Conduct Race', routePath: 'conduct-race', children: [{ id: 'participants', label: 'Participants', routePath: 'conduct-race/participants' }] },
];

const RACE_NAV_PATHS = ['plan-race', 'plan-race/races', 'conduct-race', 'conduct-race/participants'];

@Component({ template: '' })
class NavigationTestPage {}

describe('toNavRows', () => {
  it('resolves an item whose path a route declares', () => {
    const rows = toNavRows([{ id: 'nav-orders', label: 'Orders', routePath: 'orders' }], ['orders']);

    expect(rows[0]).toEqual({ id: 'nav-orders', label: 'Orders', icon: undefined, routePath: 'orders', unresolved: false, children: [] });
  });

  it('flags an item whose path nothing accounts for, and gives it no target', () => {
    const rows = toNavRows([{ id: 'nav-ghost', label: 'Ghost', routePath: 'nowhere' }], ['orders']);

    expect(rows[0].unresolved).toBe(true);
    expect(rows[0].routePath).toBeUndefined();
  });

  it('trusts a path below a known one, because a module’s own routes are not knowable here', () => {
    // `back-office` is a module mount; `lines` lives in the module definition, fetched only on navigation.
    const rows = toNavRows([{ id: 'nav-lines', label: 'Lines', routePath: 'back-office/lines' }], ['back-office']);

    expect(rows[0].routePath).toBe('back-office/lines');
    expect(rows[0].unresolved).toBe(false);
  });

  it('does not treat a group node as unresolved — it expands rather than navigates', () => {
    const rows = toNavRows([{ id: 'group', label: 'Back office', children: [{ id: 'nav-orders', label: 'Orders', routePath: 'orders' }] }], ['orders']);

    expect(rows[0].unresolved).toBe(false);
    expect(rows[0].routePath).toBeUndefined();
    expect(rows[0].children[0].routePath).toBe('orders');
  });

  it('normalises surrounding slashes before resolving', () => {
    expect(toNavRows([{ id: 'a', label: 'A', routePath: '/orders/' }], ['orders'])[0].routePath).toBe('orders');
  });

  it('treats a blank path as a group node rather than an unresolved link', () => {
    const row = toNavRows([{ id: 'a', label: 'A', routePath: '   ' }], ['orders'])[0];

    expect(row.unresolved).toBe(false);
    expect(row.routePath).toBeUndefined();
  });

  it('maps an absent tree to no rows', () => {
    expect(toNavRows(undefined, [])).toEqual([]);
  });
});

describe('activeNavPath', () => {
  it('returns the deepest active route and its navigation ancestors', () => {
    const rows = toNavRows(RACE_NAV_ITEMS, RACE_NAV_PATHS);

    expect(activeNavPath(rows, '/org/app/sailrc/plan-race/races?view=map')).toEqual(['plan', 'races']);
  });

  it('returns no expanded branch when the current route is not represented in the navigation', () => {
    const rows = toNavRows(RACE_NAV_ITEMS, RACE_NAV_PATHS);

    expect(activeNavPath(rows, '/org/app/sailrc/settings')).toEqual([]);
  });

  it('matches a placeholder route against a URL with chosen context ids, expanding its group', () => {
    const items: NavItem[] = [
      { id: 'plan', label: 'Plan Race', routePath: 'plan-race', children: [{ id: 'races', label: 'Races', routePath: 'race' }] },
      {
        id: 'conduct',
        label: 'Conduct Race',
        routePath: 'conduct-race',
        children: [{ id: 'start', label: 'Start', routePath: 'race/unknown/lap/unknown/start' }],
      },
    ];
    const rows = toNavRows(items, ['plan-race', 'race', 'conduct-race', 'race/unknown/lap/unknown/start']);

    expect(activeNavPath(rows, '/org/app/sailrc/race/70cd47d5-67c2-4da9-af08-3a530a9af66e/lap/1/start')).toEqual(['conduct', 'start']);
  });

  it('still matches a plain list route with no placeholder, and prefers the deeper placeholder route over a shorter literal one', () => {
    const items: NavItem[] = [
      { id: 'plan', label: 'Plan Race', routePath: 'plan-race', children: [{ id: 'races', label: 'Races', routePath: 'race' }] },
      {
        id: 'conduct',
        label: 'Conduct Race',
        routePath: 'conduct-race',
        children: [{ id: 'start', label: 'Start', routePath: 'race/unknown/lap/unknown/start' }],
      },
    ];
    const rows = toNavRows(items, ['plan-race', 'race', 'conduct-race', 'race/unknown/lap/unknown/start']);

    expect(activeNavPath(rows, '/org/app/sailrc/race')).toEqual(['plan', 'races']);
    expect(activeNavPath(rows, '/org/app/sailrc/race/70cd/lap/1/start')).toEqual(['conduct', 'start']);
  });

  it('does not match a placeholder route when a literal segment of it is missing from the URL', () => {
    const items: NavItem[] = [{ id: 'start', label: 'Start', routePath: 'race/unknown/lap/unknown/start' }];
    const rows = toNavRows(items, ['race/unknown/lap/unknown/start']);

    expect(activeNavPath(rows, '/org/app/sailrc/race/70cd/start')).toEqual([]);
  });
});

describe('RegionNavComponent', () => {
  let fixture: ComponentFixture<RegionNavComponent>;

  async function render(navItems: NavItem[], knownPaths: string[] = [], compact = false, currentUrl?: string, orientation: 'vertical' | 'horizontal' = 'vertical') {
    TestBed.resetTestingModule();
    // Transloco is required because the rows render their label through `ppLabel`, which injects
    // TranslocoService. With no translations registered every key falls back to the authored literal,
    // which is what the assertions below expect.
    TestBed.configureTestingModule({
      imports: [RegionNavComponent],
      providers: [provideRouter(currentUrl ? [{ path: '**', component: NavigationTestPage }] : []), provideTranslocoTesting({ translations: {} })],
    });
    fixture = TestBed.createComponent(RegionNavComponent);
    fixture.componentRef.setInput('navItems', navItems);
    fixture.componentRef.setInput('knownPaths', knownPaths);
    fixture.componentRef.setInput('compact', compact);
    fixture.componentRef.setInput('orientation', orientation);
    fixture.detectChanges();
    if (currentUrl) {
      await TestBed.inject(Router).navigateByUrl(currentUrl);
      fixture.detectChanges();
    }
    await fixture.whenStable();
  }

  function item(id: string): HTMLElement {
    return fixture.nativeElement.querySelector(`[data-testid="nav-${id}"]`);
  }

  beforeEach(() => TestBed.resetTestingModule());

  it('renders a resolved item as a relative link, so the same nav works under the designer and standalone', async () => {
    await render([{ id: 'nav-orders', label: 'Orders', routePath: 'orders' }], ['orders']);

    // Relative: no leading slash, so it resolves against whichever route hosts the shell.
    expect(item('nav-orders').getAttribute('href')).toBe('/orders');
    expect(item('nav-orders').textContent).toContain('Orders');
  });

  it('renders an unresolved item as an inert row with an explanation rather than a broken link', async () => {
    await render([{ id: 'nav-ghost', label: 'Ghost', routePath: 'nowhere' }], ['orders']);

    expect(item('nav-ghost').getAttribute('href')).toBeNull();
    expect(item('nav-ghost').className).toContain('pp-region-nav__item--unresolved');
    expect(item('nav-ghost').getAttribute('title')).toContain('No route');
  });

  it('renders a group node as an expandable row with no route explanation', async () => {
    await render([{ id: 'group', label: 'Back office', children: [{ id: 'nav-orders', label: 'Orders', routePath: 'orders' }] }], ['orders']);

    expect(item('group').localName).toBe('button');
    expect(item('group').getAttribute('href')).toBeNull();
    expect(item('group').className).not.toContain('pp-region-nav__item--unresolved');
    expect(item('group').getAttribute('title')).toBe('');
    expect(item('nav-orders')).toBeNull();
    item('group').click();
    fixture.detectChanges();
    expect(item('nav-orders').getAttribute('href')).toBe('/orders');
  });

  it('keeps nested navigation branches closed until selected', async () => {
    await render(RACE_NAV_ITEMS, RACE_NAV_PATHS);

    expect(item('races')).toBeNull();
    expect(item('participants')).toBeNull();
  });

  it('opens the current route branch and keeps its sibling closed', async () => {
    await render(RACE_NAV_ITEMS, RACE_NAV_PATHS, false, '/org/app/sailrc/plan-race/races?view=map');

    expect(item('races')).not.toBeNull();
    expect(item('participants')).toBeNull();
  });

  it('closes the previously expanded sibling when another branch is opened', async () => {
    await render(RACE_NAV_ITEMS, RACE_NAV_PATHS);

    (fixture.nativeElement.querySelector('[data-testid="nav-toggle-plan"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(item('races')).not.toBeNull();

    (fixture.nativeElement.querySelector('[data-testid="nav-toggle-conduct"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(item('races')).toBeNull();
    expect(item('participants')).not.toBeNull();
  });

  it('keeps horizontal navigation fully visible', async () => {
    await render(RACE_NAV_ITEMS, RACE_NAV_PATHS, false, undefined, 'horizontal');

    expect(item('races')).not.toBeNull();
    expect(item('participants')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="nav-toggle-plan"]')).toBeNull();
    expect(getComputedStyle(fixture.nativeElement.querySelector('mat-nav-list')).getPropertyValue('--mat-list-list-item-one-line-container-height').trim()).not.toBe('40px');
  });

  /**
   * The icon belongs in the list item's own leading slot. Shared between the two row branches through an
   * `ngTemplateOutlet` it reached the item as one opaque node and landed in the unprojected slot beside the
   * title instead — which rendered every row of the sidenav on two lines.
   */
  it('projects the icon into the list item’s leading slot rather than beside the title', async () => {
    await render([{ id: 'nav-home', label: 'Home', icon: 'home', routePath: 'home' }], ['home']);

    const row = item('nav-home');
    expect(row.querySelector('[matListItemIcon]')?.parentElement).toBe(row);
    expect(row.querySelector('.mdc-list-item__content [matListItemIcon]')).toBeNull();
    // Material's own signal that it recognized a leading icon, and what its one-line layout keys off.
    expect(row.className).toContain('mdc-list-item--with-leading-icon');
  });

  it('projects the icon of a row that does not navigate the same way', async () => {
    await render([{ id: 'group', label: 'Back office', icon: 'work', children: [] }], []);

    const row = item('group');
    expect(row.querySelector('[matListItemIcon]')?.parentElement).toBe(row);
    expect(row.className).toContain('mdc-list-item--with-leading-icon');
  });

  it('indents second- and third-level rows clearly below their parent groups', async () => {
    await render(
      [
        {
          id: 'group',
          label: 'Group',
          children: [{ id: 'child-group', label: 'Child group', children: [{ id: 'grandchild', label: 'Grandchild', routePath: 'orders' }] }],
        },
      ],
      ['orders'],
    );

    item('group').click();
    fixture.detectChanges();
    expect(item('group').style.paddingInlineStart).toBe('0px');
    expect(item('child-group').style.paddingInlineStart).toBe('24px');

    item('child-group').click();
    fixture.detectChanges();
    expect(item('grandchild').style.paddingInlineStart).toBe('48px');
  });

  it('tightens row height for vertical navigation only', async () => {
    await render([{ id: 'nav-orders', label: 'Orders', routePath: 'orders' }], ['orders']);

    const navList = fixture.nativeElement.querySelector('mat-nav-list');
    expect(getComputedStyle(navList).getPropertyValue('--mat-list-list-item-one-line-container-height').trim()).toBe('40px');
  });

  describe('compact', () => {
    it('stacks the icon over the label, a link for a resolved item', async () => {
      await render([{ id: 'nav-orders', label: 'Orders', icon: 'receipt_long', routePath: 'orders' }], ['orders'], true);

      const row = item('nav-orders');
      expect(row.localName).toBe('a');
      expect(row.getAttribute('href')).toBe('/orders');
      expect(row.querySelector('.pp-region-nav__compact-icon')?.textContent).toBe('receipt_long');
      expect(row.querySelector('.pp-region-nav__compact-label')?.textContent).toBe('Orders');
      expect(fixture.nativeElement.querySelector('mat-nav-list')).toBeNull();
    });

    it('keeps a group collapsed until selected, without indentation', async () => {
      await render([{ id: 'group', label: 'Group', children: [{ id: 'child', label: 'Child', routePath: 'orders' }] }], ['orders'], true);

      expect(item('child')).toBeNull();
      item('group').click();
      fixture.detectChanges();
      const rows = [...fixture.nativeElement.querySelectorAll('.pp-region-nav__compact-item')].map((row) => (row as HTMLElement).dataset['testid']);
      expect(rows).toEqual(['nav-group', 'nav-child']);
      expect(item('group').localName).toBe('button');
    });
  });
});
