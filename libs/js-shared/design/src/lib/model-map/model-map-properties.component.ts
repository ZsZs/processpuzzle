import { Component, computed, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { provideTranslocoScope, TranslocoDirective } from '@jsverse/transloco';
import { ModelMapConnections } from './model-map-graph';
import { kindColor } from './model-map-kinds';
import { ModelMapNode } from './model-reference.service';

/**
 * The map's property panel: what the selected element is, what it connects to, and where to edit it.
 *
 * Read-only by design — the map shows the model, and each element is edited in its own designer, one link
 * away. `kindLabel` and `relationLabel` are the page's translators, so this stays free of the key naming.
 */
@Component({
  selector: 'pp-model-map-properties',
  standalone: true,
  imports: [RouterLink, TranslocoDirective],
  providers: [provideTranslocoScope({ scope: 'design' })],
  template: `
    <ng-container *transloco="let t">
      @if (element(); as selected) {
        <h3 [style.border-left-color]="color()" data-testid="model-map-selected">{{ selected.label }}</h3>
        <p class="meta">{{ kindLabel()(selected.kind) }} · {{ selected.key }}</p>
        @if (selected.description) {
          <p>{{ selected.description }}</p>
        }
        <div class="actions">
          <button type="button" (click)="focusRequested.emit(selected.id)" data-testid="model-map-focus">{{ t('design.model_map.focus') }}</button>
          @if (designerLink(); as link) {
            <a [routerLink]="link" data-testid="model-map-open">{{ t('design.model_map.open_in_designer') }}</a>
          }
        </div>
        @for (group of groups(); track group.title) {
          @if (group.items.length > 0) {
            <h4>{{ t(group.title) }}</h4>
            <ul>
              @for (item of group.items; track item.element.id + item.relation) {
                <li>
                  <span class="relation">{{ relationLabel()(item.relation) }}</span>
                  <a href="" (click)="$event.preventDefault(); elementChosen.emit(item.element.id)">{{ item.element.label }}</a>
                  <span class="meta">({{ kindLabel()(item.element.kind) }})</span>
                </li>
              }
            </ul>
          }
        }
      } @else {
        <p class="meta" data-testid="model-map-nothing-selected">{{ t('design.model_map.select_hint') }}</p>
      }
    </ng-container>
  `,
  styles: `
    h3 {
      margin: 8px 0 0;
      padding-left: 8px;
      border-left: 5px solid;
    }
    h4 {
      margin: 12px 0 4px;
    }
    .meta {
      color: #666666;
      font-size: 12px;
    }
    .actions {
      display: flex;
      gap: 12px;
      align-items: center;
    }
    ul {
      margin: 0;
      padding-left: 16px;
      font-size: 13px;
    }
    .relation {
      color: #666666;
      margin-right: 4px;
    }
  `,
})
export class ModelMapPropertiesComponent {
  readonly element = input<ModelMapNode | undefined>(undefined);
  readonly connections = input<ModelMapConnections | undefined>(undefined);
  /** Where the designer edits this kind of element, already prefixed; `undefined` when unknown. */
  readonly designerLink = input<string | undefined>(undefined);
  readonly kindLabel = input.required<(kind: string) => string>();
  readonly relationLabel = input.required<(relation: string) => string>();

  readonly focusRequested = output<string>();
  readonly elementChosen = output<string>();

  protected readonly color = computed(() => kindColor(this.element()?.kind ?? ''));
  protected readonly groups = computed(() => [
    { title: 'design.model_map.outgoing', items: this.connections()?.outgoing ?? [] },
    { title: 'design.model_map.incoming', items: this.connections()?.incoming ?? [] },
  ]);
}
