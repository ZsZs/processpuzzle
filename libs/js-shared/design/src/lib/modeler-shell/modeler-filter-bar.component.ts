import { Component, computed, input, output } from '@angular/core';
import { provideTranslocoScope, TranslocoDirective } from '@jsverse/transloco';
import { ModelerFilterState } from './modeler-filter';
import { ModelerElementKind } from './modeler-graph';

/**
 * The shell's filter row: one toggle per element kind, and the focus controls.
 *
 * Presentational — it renders the {@link state} it is given and reports what the user did; the host applies
 * it (usually through `ModelerFilterService`) and runs `applyModelerFilter` over its graph. The kind
 * swatches make it a legend as well, which is why a kind may carry a colour.
 */
@Component({
  selector: 'pp-modeler-filter-bar',
  standalone: true,
  imports: [TranslocoDirective],
  providers: [provideTranslocoScope({ scope: 'design' })],
  template: `
    <ng-container *transloco="let t">
      @for (kind of kinds(); track kind.key) {
        <label class="kind" [attr.data-testid]="'modeler-kind-' + kind.key">
          <input type="checkbox" [checked]="!state().hiddenKinds.has(kind.key)" (change)="kindToggled.emit(kind.key)" />
          @if (kind.color) {
            <span class="swatch" [style.background]="kind.color"></span>
          }
          {{ kind.label }}
        </label>
      }
      @if (state().focusId !== null) {
        <span class="focus" data-testid="modeler-focus">
          {{ t('design.modeler_shell.focus_on') }} <strong>{{ focusLabel() }}</strong>
          <label>
            {{ t('design.modeler_shell.depth') }}
            <input type="number" min="1" [value]="state().focusDepth" (change)="onDepth($event)" data-testid="modeler-focus-depth" />
          </label>
          <button type="button" (click)="focusCleared.emit()" data-testid="modeler-focus-clear">{{ t('design.modeler_shell.show_all') }}</button>
        </span>
      }
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 16px;
      font-size: 12px;
    }
    .kind,
    .focus,
    .focus label {
      display: inline-flex;
      align-items: center;
      gap: 6px;
    }
    .swatch {
      width: 10px;
      height: 10px;
      border-radius: 2px;
    }
    input[type='number'] {
      width: 3.5em;
    }
  `,
})
export class ModelerFilterBarComponent {
  readonly kinds = input.required<readonly ModelerElementKind[]>();
  readonly state = input.required<ModelerFilterState>();
  /** What to call the focused element; the bar knows its id only. Falls back to the id. */
  readonly focusName = input<string | undefined>(undefined);

  readonly kindToggled = output<string>();
  readonly depthChanged = output<number>();
  readonly focusCleared = output<void>();

  protected readonly focusLabel = computed(() => this.focusName() ?? this.state().focusId);

  protected onDepth(event: Event): void {
    const depth = Number((event.target as HTMLInputElement).value);
    if (Number.isFinite(depth)) this.depthChanged.emit(depth);
  }
}
