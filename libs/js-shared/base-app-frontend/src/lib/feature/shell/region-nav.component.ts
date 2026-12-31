import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatListItem, MatListItemIcon, MatListItemTitle, MatNavList } from '@angular/material/list';
import { NavigationEnd, Router, RouterLink, RouterLinkActive } from '@angular/router';
import { EntityLabelPipe, WorkingContextService } from '@processpuzzle/base-entity';
import { filter } from 'rxjs';
import { ContextLink, resolveContextLink, trimSlashes } from './app-shell.model';
import { NavItem } from '../../domain/app-definition';

/** Which way the list runs. The shell decides it from `layout.preset`, not the region definition. */
export type NavOrientation = 'vertical' | 'horizontal';

/**
 * One rendered row. A view model rather than the `NavItem` itself, so that "does this item navigate, and
 * does its target exist" is decided once per definition in a pure function instead of by methods the
 * template would re-run on every change detection pass.
 */
export interface NavRow {
  id: string;
  label: string;
  /**
   * Transloco key for {@link label}, preferred over it when the key resolves. Carried onto the row rather
   * than translated here: `toNavRows` is a pure function and translation depends on the active language
   * and on which scopes have finished loading, both of which are the template's concern.
   */
  translocoId?: string;
  icon?: string;
  /** Present only when the item names a route that something accounts for — see {@link toNavRows}. */
  routePath?: string;
  /** The item names a route path, but nothing in the definition accounts for it. */
  unresolved: boolean;
  children: NavRow[];
}

/**
 * Maps the authored nav tree onto rows, resolving each `routePath` against the paths the definition
 * accounts for.
 *
 * A path counts as resolved if it equals a declared route's path *or* sits below one — below a declared
 * route, or below a mounted module's base path. The prefix rule is what keeps this from crying wolf: the
 * routes inside a module live in the module's own definition, which is fetched lazily and is not knowable
 * here, so `back-office/lines` has to be trusted on the strength of the `back-office` mount alone.
 *
 * A group node — no `routePath`, children instead — is not unresolved. It expands rather than navigates.
 */
export function toNavRows(items: NavItem[] | undefined, knownPaths: string[]): NavRow[] {
  return (items ?? []).map((item) => {
    const routePath = normalize(item.routePath);
    const resolved = routePath !== undefined && knownPaths.some((known) => routePath === known || routePath.startsWith(`${known}/`));
    return {
      id: item.id,
      label: item.label,
      translocoId: item.translocoId,
      icon: item.icon,
      ...(resolved ? { routePath } : {}),
      unresolved: routePath !== undefined && !resolved,
      children: toNavRows(item.children, knownPaths),
    };
  });
}

/**
 * A route path as it is compared and linked: no surrounding slashes, since `RouteDefinition.path` is
 * relative with no leading slash by contract and a nav item may still have been authored with one.
 * Whitespace-only counts as absent — an item mid-authoring is a group node, not a broken link.
 */
function normalize(routePath: string | undefined): string | undefined {
  const trimmed = trimSlashes(routePath?.trim() ?? '').trim();
  return trimmed ? trimmed : undefined;
}

/**
 * Renders the nav tree of the `sidenav` region — in the sidenav for the two sidenav presets, and
 * horizontally in the header row for `top-nav`. One component for both, because the tree and its
 * grouping rules are the same either way and only the axis differs.
 *
 * Links are relative, which is what makes the same component work in the designer's Preview tab and in a
 * standalone deployment: `routerLink="orders"` resolves against whichever route hosts the shell, so it
 * becomes `…/app-definition/demo/preview/orders` under the designer and `/orders` under a runtime host,
 * with nothing here needing to know which.
 *
 * An item whose target nothing accounts for is rendered as an inert row with a title, not as a link that
 * would navigate into a 404. A dangling `routePath` is a *warning* server-side by design — it may name a
 * route of a module authored later — so the shell has to render it as something rather than reject it.
 *
 * `translocoId` is preferred over `label` where it resolves, through the impure `ppLabel` pipe — so a row
 * shows the authored literal until the scope that owns its key has loaded, then re-renders. A nav label is
 * *tenant* content living under a module's own scope, which for an authored module is served by the
 * backend rather than shipped as an asset; `ppLabel` falling back is the normal case, not a defect.
 */
@Component({
  selector: 'pp-region-nav',
  standalone: true,
  imports: [MatNavList, MatListItem, MatListItemIcon, MatListItemTitle, MatIconButton, MatIcon, NgTemplateOutlet, RouterLink, RouterLinkActive, EntityLabelPipe],
  template: `
    @if (compact()) {
      <nav class="pp-region-nav--compact">
        <ng-container *ngTemplateOutlet="compactRowList; context: { $implicit: rows(), ancestorIds: [] }"></ng-container>
      </nav>
    } @else {
      <mat-nav-list [class.pp-region-nav--horizontal]="orientation() === 'horizontal'">
        <ng-container *ngTemplateOutlet="rowList; context: { $implicit: rows(), depth: 0, ancestorIds: [] }"></ng-container>
      </mat-nav-list>
    }

    <!--
      Recursive through ngTemplateOutlet: a NavItem nests in itself, so the depth is not knowable here.

      The icon and the title are spelled out in both branches rather than shared through one more template.
      A list item sorts its content with an ng-content selector on [matListItemIcon], and a projection
      selector is matched at compile time against the element's own children — so anything arriving through
      ngTemplateOutlet is one opaque node to it, and lands in the unprojected slot beside the title. That is
      what put the icon on a line of its own above every label.
    -->
    <ng-template #rowList let-rows let-depth="depth" let-ancestorIds="ancestorIds">
      @for (row of rows; track row.id) {
        @if (row.children.length && orientation() === 'vertical') {
          @if (row.routePath; as routePath) {
            <div class="pp-region-nav__branch" [style.padding-inline-start.px]="depth * 24">
              <a
                mat-list-item
                class="pp-region-nav__item"
                [routerLink]="routePath"
                routerLinkActive="pp-region-nav__item--active"
                [attr.data-testid]="'nav-' + row.id"
              >
                @if (row.icon) {
                  <span matListItemIcon class="material-symbols-outlined">{{ row.icon }}</span>
                }
                <div matListItemTitle>{{ row.translocoId | ppLabel: row.label }}</div>
              </a>
              <button
                mat-icon-button
                type="button"
                class="pp-region-nav__toggle"
                [attr.aria-label]="(isExpanded(row, ancestorIds) ? 'Collapse ' : 'Expand ') + row.label"
                [attr.aria-expanded]="isExpanded(row, ancestorIds)"
                [attr.data-testid]="'nav-toggle-' + row.id"
                (click)="toggle(row, ancestorIds)"
              >
                <mat-icon aria-hidden="true">{{ isExpanded(row, ancestorIds) ? 'expand_more' : 'chevron_right' }}</mat-icon>
              </button>
            </div>
          } @else {
            <button
              mat-list-item
              type="button"
              class="pp-region-nav__item pp-region-nav__group"
              [class.pp-region-nav__item--unresolved]="row.unresolved"
              [title]="row.unresolved ? 'No route of this application matches this navigation entry yet.' : ''"
              [style.padding-inline-start.px]="depth * 24"
              [attr.aria-expanded]="isExpanded(row, ancestorIds)"
              [attr.data-testid]="'nav-' + row.id"
              (click)="toggle(row, ancestorIds)"
            >
              @if (row.icon) {
                <span matListItemIcon class="material-symbols-outlined">{{ row.icon }}</span>
              }
              <div matListItemTitle class="pp-region-nav__group-label">
                <span>{{ row.translocoId | ppLabel: row.label }}</span>
                <mat-icon aria-hidden="true">{{ isExpanded(row, ancestorIds) ? 'expand_more' : 'chevron_right' }}</mat-icon>
              </div>
            </button>
          }
        } @else if (row.routePath; as routePath) {
          <!-- An anchor, not a bare list item: RouterLink only writes href onto one, and without it the row
               is not a real link — no middle-click, no open-in-new-tab, no keyboard activation. -->
          <a
            mat-list-item
            class="pp-region-nav__item"
            [routerLink]="routePath"
            routerLinkActive="pp-region-nav__item--active"
            [style.padding-inline-start.px]="depth * 24"
            [attr.data-testid]="'nav-' + row.id"
          >
            @if (row.icon) {
              <span matListItemIcon class="material-symbols-outlined">{{ row.icon }}</span>
            }
            <div matListItemTitle>{{ row.translocoId | ppLabel: row.label }}</div>
          </a>
        } @else {
          <mat-list-item
            class="pp-region-nav__item"
            [class.pp-region-nav__item--unresolved]="row.unresolved"
            [title]="row.unresolved ? 'No route of this application matches this navigation entry yet.' : ''"
            [style.padding-inline-start.px]="depth * 24"
            [attr.data-testid]="'nav-' + row.id"
          >
            @if (row.icon) {
              <span matListItemIcon class="material-symbols-outlined">{{ row.icon }}</span>
            }
            <div matListItemTitle>{{ row.translocoId | ppLabel: row.label }}</div>
          </mat-list-item>
        }
        @if (row.children.length && (orientation() !== 'vertical' || isExpanded(row, ancestorIds))) {
          <ng-container *ngTemplateOutlet="rowList; context: { $implicit: row.children, depth: depth + 1, ancestorIds: [...ancestorIds, row.id] }"></ng-container>
        }
      }
    </ng-template>
    <!--
      The compact rows of a tablet layout: the icon above a short label, so the drawer — which is sized to its
      content — narrows to a rail. Plain elements rather than list items, whose fixed height and leading-icon
      slot are exactly the row layout this replaces. Nesting is shown by order alone; a rail has no room for
      indentation.
    -->
    <ng-template #compactRowList let-rows let-ancestorIds="ancestorIds">
      @for (row of rows; track row.id) {
        @if (row.children.length && orientation() === 'vertical') {
          @if (row.routePath; as routePath) {
            <div class="pp-region-nav__compact-branch">
              <a class="pp-region-nav__compact-item" [routerLink]="routePath" routerLinkActive="pp-region-nav__item--active" [attr.data-testid]="'nav-' + row.id">
                @if (row.icon) {
                  <span class="material-symbols-outlined pp-region-nav__compact-icon">{{ row.icon }}</span>
                }
                <span class="pp-region-nav__compact-label">{{ row.translocoId | ppLabel: row.label }}</span>
              </a>
              <button
                type="button"
                class="pp-region-nav__compact-toggle"
                [attr.aria-label]="(isExpanded(row, ancestorIds) ? 'Collapse ' : 'Expand ') + row.label"
                [attr.aria-expanded]="isExpanded(row, ancestorIds)"
                [attr.data-testid]="'nav-toggle-' + row.id"
                (click)="toggle(row, ancestorIds)"
              >
                <span class="material-symbols-outlined" aria-hidden="true">{{ isExpanded(row, ancestorIds) ? 'expand_more' : 'chevron_right' }}</span>
              </button>
            </div>
          } @else {
            <button
              type="button"
              class="pp-region-nav__compact-item pp-region-nav__compact-group"
              [class.pp-region-nav__item--unresolved]="row.unresolved"
              [title]="row.unresolved ? 'No route of this application matches this navigation entry yet.' : ''"
              [attr.aria-expanded]="isExpanded(row, ancestorIds)"
              [attr.data-testid]="'nav-' + row.id"
              (click)="toggle(row, ancestorIds)"
            >
              @if (row.icon) {
                <span class="material-symbols-outlined pp-region-nav__compact-icon">{{ row.icon }}</span>
              }
              <span class="pp-region-nav__compact-label">{{ row.translocoId | ppLabel: row.label }}</span>
              <span class="material-symbols-outlined pp-region-nav__compact-group-toggle" aria-hidden="true">{{ isExpanded(row, ancestorIds) ? 'expand_more' : 'chevron_right' }}</span>
            </button>
          }
        } @else if (row.routePath; as routePath) {
          <a class="pp-region-nav__compact-item" [routerLink]="routePath" routerLinkActive="pp-region-nav__item--active" [attr.data-testid]="'nav-' + row.id">
            @if (row.icon) {
              <span class="material-symbols-outlined pp-region-nav__compact-icon">{{ row.icon }}</span>
            }
            <span class="pp-region-nav__compact-label">{{ row.translocoId | ppLabel: row.label }}</span>
          </a>
        } @else {
          <span
            class="pp-region-nav__compact-item"
            [class.pp-region-nav__item--unresolved]="row.unresolved"
            [title]="row.unresolved ? 'No route of this application matches this navigation entry yet.' : ''"
            [attr.data-testid]="'nav-' + row.id"
          >
            @if (row.icon) {
              <span class="material-symbols-outlined pp-region-nav__compact-icon">{{ row.icon }}</span>
            }
            <span class="pp-region-nav__compact-label">{{ row.translocoId | ppLabel: row.label }}</span>
          </span>
        }
        @if (row.children.length && (orientation() !== 'vertical' || isExpanded(row, ancestorIds))) {
          <ng-container *ngTemplateOutlet="compactRowList; context: { $implicit: row.children, ancestorIds: [...ancestorIds, row.id] }"></ng-container>
        }
      }
    </ng-template>
  `,
  styles: [
    `
      :host {
        display: block;
      }
      .pp-region-nav--horizontal {
        display: flex;
        padding-top: 0;
      }
      mat-nav-list:not(.pp-region-nav--horizontal) {
        --mat-list-list-item-one-line-container-height: 40px;
      }
      .pp-region-nav--horizontal .pp-region-nav__item {
        width: auto;
      }
      .pp-region-nav__branch {
        align-items: center;
        display: flex;
      }
      .pp-region-nav__branch .pp-region-nav__item {
        flex: 1;
        min-width: 0;
        width: auto;
      }
      .pp-region-nav__toggle {
        flex: none;
        margin-inline-end: 8px;
      }
      .pp-region-nav__group-label {
        align-items: center;
        display: flex;
        justify-content: space-between;
      }
      .pp-region-nav__group-label mat-icon {
        flex: none;
        margin-inline-start: 8px;
      }
      .pp-region-nav--compact {
        display: flex;
        flex-direction: column;
        gap: 4px;
        padding: 8px 4px;
      }
      .pp-region-nav__compact-item {
        align-items: center;
        border-radius: 8px;
        color: inherit;
        display: flex;
        flex-direction: column;
        gap: 2px;
        padding: 6px 4px;
        text-decoration: none;
      }
      button.pp-region-nav__compact-item {
        background: none;
        border: 0;
        color: inherit;
        cursor: pointer;
        font: inherit;
      }
      .pp-region-nav__compact-branch {
        align-items: center;
        display: flex;
      }
      .pp-region-nav__compact-branch > a {
        flex: 1;
        min-width: 0;
      }
      .pp-region-nav__compact-toggle {
        background: none;
        border: 0;
        color: inherit;
        cursor: pointer;
        padding: 2px;
      }
      .pp-region-nav__compact-group {
        position: relative;
      }
      .pp-region-nav__compact-group-toggle {
        font-size: 14px;
        position: absolute;
        right: 2px;
        top: 2px;
      }
      a.pp-region-nav__compact-item:hover,
      button.pp-region-nav__compact-item:hover,
      .pp-region-nav__compact-item.pp-region-nav__item--active {
        background-color: color-mix(in srgb, currentColor 12%, transparent);
      }
      .pp-region-nav__compact-label {
        font: var(--mat-sys-label-small);
        max-width: 80px;
        overflow: hidden;
        text-align: center;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      .pp-region-nav__item--unresolved {
        font-style: italic;
        opacity: 0.6;
      }
    `,
  ],
})
export class RegionNavComponent {
  readonly navItems = input<NavItem[]>([]);
  readonly orientation = input<NavOrientation>('vertical');
  /**
   * Icon-over-label rows for a narrow layout. Set by the shell on a tablet layout, where a content-sized
   * drawer with full rows would take too much of the screen; meaningless for the horizontal nav.
   */
  readonly compact = input(false);
  /** Route paths the definition accounts for, supplied by `AppRegionRenderer`. See {@link toNavRows}. */
  readonly knownPaths = input<string[]>([]);

  /** Routes bound to a working context, supplied by `AppRegionRenderer`: their nav entries lead into the context. */
  readonly contextLinks = input<ContextLink[]>([]);

  private readonly router = inject(Router);
  private readonly currentUrl = signal(this.router.url);
  private readonly manualExpandedPath = signal<string[] | undefined>(undefined);
  private readonly workingContext = inject(WorkingContextService);
  private readonly activeIds = computed(() => Object.fromEntries(this.workingContext.active().map((context) => [context.name, context.id])));

  protected readonly rows = computed(() => this.withContextLinks(toNavRows(this.navItems(), this.knownPaths())));
  private readonly activeExpandedPath = computed(() => activeNavPath(this.rows(), this.currentUrl()));
  private readonly expandedPath = computed(() => this.manualExpandedPath() ?? this.activeExpandedPath());

  constructor() {
    this.router.events
      .pipe(
        filter((event): event is NavigationEnd => event instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe((event) => {
        this.currentUrl.set(event.urlAfterRedirects);
        this.manualExpandedPath.set(undefined);
      });
  }

  protected isExpanded(row: NavRow, ancestorIds: string[]): boolean {
    const path = this.expandedPath();
    return ancestorIds.every((id, index) => path[index] === id) && path[ancestorIds.length] === row.id;
  }

  protected toggle(row: NavRow, ancestorIds: string[]): void {
    const path = this.expandedPath();
    this.manualExpandedPath.set(this.isExpanded(row, ancestorIds) ? path.slice(0, ancestorIds.length) : [...ancestorIds, row.id]);
  }

  private withContextLinks(rows: NavRow[]): NavRow[] {
    const links = this.contextLinks();
    if (links.length === 0) return rows;
    const activeIds = this.activeIds();
    return rows.map((row) => ({ ...row, ...(row.routePath ? { routePath: resolveContextLink(row.routePath, links, activeIds) } : {}), children: this.withContextLinks(row.children) }));
  }
}

/** Ancestors of the deepest navigation route represented in the current URL. */
export function activeNavPath(rows: NavRow[], url: string): string[] {
  const urlSegments = pathSegments(url);
  let best: { ids: string[]; routeLength: number } | undefined;

  const visit = (items: NavRow[], ancestors: string[]) => {
    for (const row of items) {
      const routeSegments = pathSegments(row.routePath);
      const ids = [...ancestors, row.id];
      if (
        routeSegments.length > 0 &&
        containsSegments(urlSegments, routeSegments) &&
        (!best || routeSegments.length > best.routeLength || (routeSegments.length === best.routeLength && ids.length > best.ids.length))
      ) {
        best = { ids, routeLength: routeSegments.length };
      }
      visit(row.children, ids);
    }
  };

  visit(rows, []);
  return best?.ids ?? [];
}

function pathSegments(path: string | undefined): string[] {
  const withoutQueryOrFragment = (path ?? '').split(/[?#]/, 1)[0];
  return trimSlashes(withoutQueryOrFragment).split('/').filter(Boolean);
}

const CONTEXT_PLACEHOLDER = 'unknown';

/**
 * True when `candidate` occurs as a run of `path`. A `unknown` segment in the candidate is the routing placeholder for
 * a context object (see `routing-context-redesign.md`), so it matches any single URL segment: the nav row
 * `race/unknown/lap/unknown/start` is active on `race/<id>/lap/<id>/start`.
 */
function containsSegments(path: string[], candidate: string[]): boolean {
  const matches = (segment: string, urlSegment: string) => segment === CONTEXT_PLACEHOLDER || segment === urlSegment;
  return candidate.length <= path.length && path.some((_, index) => candidate.every((segment, offset) => matches(segment, path[index + offset])));
}
