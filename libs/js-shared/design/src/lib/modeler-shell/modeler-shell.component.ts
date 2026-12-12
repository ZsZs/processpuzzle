import { Component, input, model } from '@angular/core';
import { provideTranslocoScope, TranslocoDirective } from '@jsverse/transloco';

/**
 * The standard modeler layout: a toolbar over a filter row, then a tools panel, the drawing canvas and a
 * property panel side by side.
 *
 * It owns the arrangement and nothing else. Each region is a projection slot, filled by whoever composes the
 * modeler — a feature supplies its palette, canvas and panel components, and the composing designer drops
 * them in:
 *
 * - `[ppModelerToolbar]` — actions such as save and layout reset
 * - `[ppModelerFilter]` — the filter row, usually a `pp-modeler-filter-bar`
 * - `[ppModelerTools]` — the palette or tool list, left
 * - the default slot — the canvas
 * - `[ppModelerProperties]` — the property panel, right
 *
 * The side panels collapse, and a modeler without one sets `showTools` / `showProperties` to false. The
 * shell knows no feature and no diagram library, so a canvas inside it is whatever the host projects.
 *
 * The canvas region is given a definite height of its own: ng-diagram draws nothing without one.
 */
@Component({
  selector: 'pp-modeler-shell',
  standalone: true,
  imports: [TranslocoDirective],
  providers: [provideTranslocoScope({ scope: 'design' })],
  template: `
    <ng-container *transloco="let t">
      <header class="toolbar"><ng-content select="[ppModelerToolbar]" /></header>
      <div class="filter"><ng-content select="[ppModelerFilter]" /></div>
      <div class="body">
        @if (showTools()) {
          <aside class="tools" [class.collapsed]="!toolsOpen()" data-testid="modeler-tools">
            <button type="button" class="collapse" (click)="toolsOpen.set(!toolsOpen())" [attr.aria-expanded]="toolsOpen()" [attr.aria-label]="t('design.modeler_shell.tools')" data-testid="modeler-tools-toggle">
              {{ toolsOpen() ? '‹' : '›' }}
            </button>
            <div class="content" [hidden]="!toolsOpen()"><ng-content select="[ppModelerTools]" /></div>
          </aside>
        }
        <main class="canvas" data-testid="modeler-canvas"><ng-content /></main>
        @if (showProperties()) {
          <aside class="properties" [class.collapsed]="!propertiesOpen()" data-testid="modeler-properties">
            <button
              type="button"
              class="collapse"
              (click)="propertiesOpen.set(!propertiesOpen())"
              [attr.aria-expanded]="propertiesOpen()"
              [attr.aria-label]="t('design.modeler_shell.properties')"
              data-testid="modeler-properties-toggle"
            >
              {{ propertiesOpen() ? '›' : '‹' }}
            </button>
            <div class="content" [hidden]="!propertiesOpen()"><ng-content select="[ppModelerProperties]" /></div>
          </aside>
        }
      </div>
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      height: 100%;
      min-height: 0;
    }
    .toolbar,
    .filter {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 4px 12px;
    }
    .filter {
      border-bottom: 1px solid var(--mat-sys-outline-variant, #cccccc);
    }
    .body {
      display: flex;
      flex: 1;
      min-height: 0;
    }
    .canvas {
      flex: 1;
      min-width: 0;
      position: relative;
      /* ng-diagram needs an ancestor with a definite height. */
      height: 100%;
    }
    .tools,
    .properties {
      display: flex;
      flex-direction: column;
      width: 260px;
      overflow: auto;
    }
    .tools {
      border-right: 1px solid var(--mat-sys-outline-variant, #cccccc);
    }
    .properties {
      border-left: 1px solid var(--mat-sys-outline-variant, #cccccc);
    }
    .collapsed {
      width: 32px;
      overflow: hidden;
    }
    .collapse {
      align-self: flex-end;
      border: 0;
      background: none;
      cursor: pointer;
      padding: 4px 8px;
    }
    .content {
      padding: 0 12px 12px;
    }
  `,
})
export class ModelerShellComponent {
  readonly showTools = input(true);
  readonly showProperties = input(true);
  /** Two-way, so a host can remember or drive whether the panels are open. */
  readonly toolsOpen = model(true);
  readonly propertiesOpen = model(true);
}
