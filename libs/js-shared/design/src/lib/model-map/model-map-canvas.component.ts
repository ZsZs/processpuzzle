import { Component, DestroyRef, effect, inject, Injector, input, output, signal } from '@angular/core';
import { initializeModel, NgDiagramComponent, NgDiagramConfig, NgDiagramEdgeTemplateMap, NgDiagramNodeTemplateMap, NgDiagramViewportService, provideNgDiagram, SelectionChangedEvent } from 'ng-diagram';
import { ModelMapEdgeComponent } from './model-map-edge.component';
import { MODEL_MAP_EDGE_TYPE, MODEL_MAP_NODE_TYPE, ModelMapDiagramEdge, ModelMapDiagramNode } from './model-map-graph';
import { ModelMapNodeComponent } from './model-map-node.component';

/**
 * What a user may and may not do on the map's canvas. The map is read-only: nodes may be dragged — the
 * arrangement is the one thing it lets the user change — but no edge can be drawn or relinked, nothing can
 * be grouped, and the delete / cut / paste shortcuts are dropped, since each would act on the in-memory graph
 * and only make it disagree with the model it draws. Selection stays available: reading an element is not
 * a change.
 */
export const MODEL_MAP_CONFIG: NgDiagramConfig = {
  linking: { validateConnection: () => false },
  grouping: { canGroup: () => false },
  zoom: { zoomToFit: { onInit: true, padding: 40 } },
  zIndex: { elevateOnSelection: false },
  shortcuts: [],
};

/** Waits for ng-diagram to measure the rebuilt nodes before fitting, which it cannot do on unmeasured ones. */
const REFIT_DELAY_MS = 150;

/**
 * Draws a graph it is handed and reports two things back: which element is selected, and where the nodes
 * sit after the user moved one. It knows nothing of the model it draws — the page filters, lays out and
 * converts, and rebuilds this canvas's model by changing its inputs.
 */
@Component({
  selector: 'pp-model-map-canvas',
  standalone: true,
  imports: [NgDiagramComponent],
  providers: [provideNgDiagram()],
  template: `
    <ng-diagram
      [model]="model()"
      [config]="config"
      [nodeTemplateMap]="nodeTemplateMap"
      [edgeTemplateMap]="edgeTemplateMap"
      (selectionChanged)="onSelectionChanged($event)"
      (nodeDragEnded)="positionsChanged.emit(toPositions())"
    />
  `,
  styles: `
    :host {
      display: flex;
      height: 100%;
      min-height: 300px;
    }
    /* A flex item's automatic minimum would otherwise let the canvas content widen it. */
    ng-diagram {
      flex: 1;
      min-width: 0;
    }
  `,
})
export class ModelMapCanvasComponent {
  readonly nodes = input<readonly ModelMapDiagramNode[]>([]);
  readonly edges = input<readonly ModelMapDiagramEdge[]>([]);

  /** The id of the single selected element, or `undefined` when there is none or several. */
  readonly elementSelected = output<string | undefined>();
  /** Every node's position, after a drag. */
  readonly positionsChanged = output<ReadonlyMap<string, { x: number; y: number }>>();

  readonly config = MODEL_MAP_CONFIG;
  readonly nodeTemplateMap = new NgDiagramNodeTemplateMap([[MODEL_MAP_NODE_TYPE, ModelMapNodeComponent]]);
  readonly edgeTemplateMap = new NgDiagramEdgeTemplateMap([[MODEL_MAP_EDGE_TYPE, ModelMapEdgeComponent]]);

  private readonly injector = inject(Injector);
  private readonly viewport = inject(NgDiagramViewportService);
  private readonly destroyRef = inject(DestroyRef);
  private refitTimer?: ReturnType<typeof setTimeout>;

  readonly model = signal(initializeModel({ nodes: [], edges: [] }, this.injector));

  constructor() {
    effect(() => {
      // A rebuilt graph is a new set of elements: whatever was selected in the old one is gone.
      this.elementSelected.emit(undefined);
      this.model.set(initializeModel({ nodes: [...this.nodes()], edges: [...this.edges()] }, this.injector));
      clearTimeout(this.refitTimer);
      this.refitTimer = setTimeout(() => void this.refit(), REFIT_DELAY_MS);
    });
    this.destroyRef.onDestroy(() => clearTimeout(this.refitTimer));
  }

  toPositions(): ReadonlyMap<string, { x: number; y: number }> {
    return new Map(this.model().getNodes().map((node) => [node.id, { x: node.position.x, y: node.position.y }]));
  }

  /** Best effort: a canvas not yet measured, or already gone, simply stays where it is. */
  private async refit(): Promise<void> {
    try {
      await this.viewport.zoomToFit({ padding: 40 });
    } catch {
      // nothing to fit
    }
  }

  protected onSelectionChanged({ selectedNodes, selectedEdges }: SelectionChangedEvent): void {
    this.elementSelected.emit(selectedNodes.length === 1 && selectedEdges.length === 0 ? selectedNodes[0].id : undefined);
  }
}
