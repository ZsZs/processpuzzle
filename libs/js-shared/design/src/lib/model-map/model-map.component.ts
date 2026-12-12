import { Component, computed, inject, signal } from '@angular/core';
import { provideTranslocoScope, translateSignal, TranslocoDirective } from '@jsverse/transloco';
import { DESIGN_ROUTE_PREFIX } from '@processpuzzle/util';
import { applyModelerFilter, ModelerElementKind, ModelerFilterBarComponent, ModelerFilterService, ModelerLayoutService, ModelerSelectionService, ModelerShellComponent } from '../modeler-shell';
import { connectionsOf, toDiagramEdges, toDiagramNodes } from './model-map-graph';
import { kindColor, kindDesignerSection, MODEL_MAP_KINDS, MODEL_MAP_RELATIONS } from './model-map-kinds';
import { ModelMapCanvasComponent } from './model-map-canvas.component';
import { MODEL_MAP_LAYOUT_STORE } from './model-map-layout.store';
import { ModelMapPropertiesComponent } from './model-map-properties.component';
import { ModelMap, ModelReferenceService } from './model-reference.service';

/** The one saved arrangement the map has so far; saved views join it when there is something to name them. */
const DEFAULT_VIEW = 'all';

/**
 * The model map: every entity, rule, state machine and event of the organization, and how they depend on one
 * another, on the standard modeler shell.
 *
 * The page holds what the user has decided — which kinds are hidden, what is focused, where nodes were
 * dragged — and derives the picture from it: filter, then lay out around the positions it already has, then
 * convert for the canvas. The canvas itself knows none of that.
 */
@Component({
  selector: 'pp-model-map',
  standalone: true,
  imports: [ModelerShellComponent, ModelerFilterBarComponent, ModelMapCanvasComponent, ModelMapPropertiesComponent, TranslocoDirective],
  providers: [provideTranslocoScope({ scope: 'design' }), ModelerFilterService, ModelerSelectionService],
  template: `
    <ng-container *transloco="let t">
      <pp-modeler-shell [showTools]="false">
        <ng-container ppModelerToolbar>
          <button type="button" (click)="reload()" data-testid="model-map-reload">{{ t('design.model_map.reload') }}</button>
          <button type="button" (click)="saveLayout()" data-testid="model-map-save">{{ t('design.model_map.save_layout') }}</button>
          <button type="button" (click)="resetLayout()" data-testid="model-map-reset">{{ t('design.model_map.reset_layout') }}</button>
          @if (status(); as text) {
            <span class="status" data-testid="model-map-status">{{ text }}</span>
          }
        </ng-container>
        <pp-modeler-filter-bar
          ppModelerFilter
          [kinds]="kinds()"
          [state]="filter.state()"
          [focusName]="focusName()"
          (kindToggled)="filter.toggleKind($event)"
          (depthChanged)="filter.setFocusDepth($event)"
          (focusCleared)="filter.clearFocus()"
        />
        @if (loading()) {
          <p class="notice" data-testid="model-map-loading">{{ t('design.model_map.loading') }}</p>
        } @else if (isEmpty()) {
          <p class="notice" data-testid="model-map-empty">{{ t('design.model_map.empty') }}</p>
        }
        <pp-model-map-canvas [nodes]="graph().nodes" [edges]="graph().edges" (elementSelected)="onElementSelected($event)" (positionsChanged)="onPositionsChanged($event)" />
        <pp-model-map-properties
          ppModelerProperties
          [element]="selectedElement()"
          [connections]="selectedConnections()"
          [designerLink]="designerLink()"
          [kindLabel]="kindLabel"
          [relationLabel]="relationLabel"
          (focusRequested)="filter.focusOn($event)"
          (elementChosen)="filter.focusOn($event)"
        />
      </pp-modeler-shell>
    </ng-container>
  `,
  styles: `
    :host {
      display: block;
      /* The designer workbench gives its content no definite height, and the canvas needs one. */
      height: calc(100vh - 140px);
      min-height: 400px;
    }
    .status {
      font-size: 12px;
      color: #666666;
    }
    .notice {
      position: absolute;
      z-index: 1;
      margin: 12px;
      color: #666666;
    }
  `,
})
export class ModelMapComponent {
  protected readonly filter = inject(ModelerFilterService);
  private readonly selection = inject(ModelerSelectionService);
  private readonly references = inject(ModelReferenceService);
  private readonly layout = inject(ModelerLayoutService);
  private readonly layoutStore = inject(MODEL_MAP_LAYOUT_STORE);
  private readonly prefix = inject(DESIGN_ROUTE_PREFIX);

  private readonly kindLabels = Object.fromEntries(MODEL_MAP_KINDS.map((kind) => [kind, translateSignal(`model_map.kind_${kind}`)]));
  private readonly relationLabels = Object.fromEntries(MODEL_MAP_RELATIONS.map((relation) => [relation, translateSignal(`model_map.relation_${relation.replace(/\s+/g, '_')}`)]));
  private readonly savedMessage = translateSignal('model_map.saved');
  private readonly unresolvedMessage = translateSignal('model_map.unresolved');
  private readonly failedMessage = translateSignal('model_map.failed');

  protected readonly map = signal<ModelMap | undefined>(undefined);
  protected readonly loading = signal(true);
  /** What was saved; empty means Dagre places everything. A signal, because loading or resetting it must rebuild the picture. */
  protected readonly positions = signal<ReadonlyMap<string, { x: number; y: number }>>(new Map());
  /**
   * Where the user has dragged nodes since. Deliberately not a signal: a drag leaves the canvas exactly as the user
   * made it, and rebuilding it from this would only clear the selection and refit the zoom. It is read the next
   * time the picture is rebuilt for another reason, so a filter change keeps the arrangement.
   */
  private arranged = new Map<string, { x: number; y: number }>();
  private readonly savedNotice = signal(false);
  private readonly saveFailed = signal(false);
  private readonly saveFailedMessage = translateSignal('model_map.save_failed');

  protected readonly kindLabel = (kind: string): string => this.kindLabels[kind]?.() ?? kind;
  protected readonly relationLabel = (relation: string): string => this.relationLabels[relation]?.() ?? relation;

  protected readonly kinds = computed<ModelerElementKinds>(() => {
    const present = new Set((this.map()?.nodes ?? []).map((node) => node.kind));
    return MODEL_MAP_KINDS.filter((kind) => present.has(kind)).map((kind) => ({ key: kind, label: this.kindLabel(kind), color: kindColor(kind) }));
  });

  protected readonly graph = computed(() => {
    const map = this.map();
    if (!map) return { nodes: [], edges: [] };
    const all = toDiagramNodes(map);
    const filtered = applyModelerFilter(all, map.edges, this.filter.state());
    return { nodes: this.layout.place(filtered.nodes, filtered.edges, this.placed()), edges: toDiagramEdges(filtered.edges, this.relationLabel) };
  });

  protected readonly isEmpty = computed(() => !this.loading() && (this.map()?.nodes.length ?? 0) === 0);

  protected readonly selectedElement = computed(() => {
    const id = this.selection.selection()?.id;
    return id ? this.map()?.nodes.find((node) => node.id === id) : undefined;
  });
  protected readonly selectedConnections = computed(() => {
    const map = this.map();
    const id = this.selectedElement()?.id;
    return map && id ? connectionsOf(map, id) : undefined;
  });
  protected readonly designerLink = computed(() => {
    const section = this.selectedElement() ? kindDesignerSection(this.selectedElement()?.kind ?? '') : undefined;
    return section ? `${this.prefix}/design/${section}` : undefined;
  });
  protected readonly focusName = computed(() => this.map()?.nodes.find((node) => node.id === this.filter.state().focusId)?.label);

  protected readonly status = computed(() => {
    const map = this.map();
    const parts = [
      this.saveFailed() ? this.saveFailedMessage() : '',
      this.savedNotice() ? this.savedMessage() : '',
      map?.unresolvedEdges ? `${map.unresolvedEdges} ${this.unresolvedMessage()}` : '',
      map?.failedContributors ? `${map.failedContributors} ${this.failedMessage()}` : '',
    ];
    return parts.filter(Boolean).join(' · ');
  });

  constructor() {
    void this.reload();
  }

  protected async reload(): Promise<void> {
    this.loading.set(true);
    const [map, saved] = await Promise.all([this.references.collect(), this.layoutStore.load(DEFAULT_VIEW)]);
    this.arranged = new Map();
    this.positions.set(new Map(Object.entries(saved)));
    this.map.set(map);
    this.loading.set(false);
    this.savedNotice.set(false);
  }

  protected onPositionsChanged(moved: ReadonlyMap<string, { x: number; y: number }>): void {
    this.arranged = new Map([...this.arranged, ...moved]);
  }

  private placed(): ReadonlyMap<string, { x: number; y: number }> {
    return new Map([...this.positions(), ...this.arranged]);
  }

  protected onElementSelected(id: string | undefined): void {
    const element = id ? this.map()?.nodes.find((node) => node.id === id) : undefined;
    if (element) this.selection.select({ kind: element.kind, id: element.id, data: element });
    else this.selection.clear();
  }

  protected async saveLayout(): Promise<void> {
    try {
      await this.layoutStore.save(DEFAULT_VIEW, Object.fromEntries(this.placed()));
      this.saveFailed.set(false);
      this.savedNotice.set(true);
    } catch {
      // The central handler has told the user why; the status keeps saying that the arrangement is not saved.
      this.savedNotice.set(false);
      this.saveFailed.set(true);
    }
  }

  protected async resetLayout(): Promise<void> {
    await this.layoutStore.clear(DEFAULT_VIEW);
    this.arranged = new Map();
    this.positions.set(new Map());
    this.savedNotice.set(false);
  }
}

type ModelerElementKinds = ModelerElementKind[];
