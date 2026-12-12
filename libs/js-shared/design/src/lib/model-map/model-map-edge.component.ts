import { Component, computed, input } from '@angular/core';
import { Edge, NgDiagramBaseEdgeComponent, NgDiagramBaseEdgeLabelComponent, NgDiagramDefaultEdgeLabelComponent, NgDiagramEdgeTemplate } from 'ng-diagram';
import { ModelMapEdgeData } from './model-map-graph';

/** A dependency, printed with how the one names the other. */
@Component({
  selector: 'pp-model-map-edge',
  standalone: true,
  imports: [NgDiagramBaseEdgeComponent, NgDiagramBaseEdgeLabelComponent, NgDiagramDefaultEdgeLabelComponent],
  template: `
    <ng-diagram-base-edge [edge]="edge()" targetArrowhead="ng-diagram-arrow">
      @if (label(); as text) {
        <ng-diagram-base-edge-label id="edge-label" [positionOnEdge]="0.5">
          <ng-diagram-default-edge-label>{{ text }}</ng-diagram-default-edge-label>
        </ng-diagram-base-edge-label>
      }
    </ng-diagram-base-edge>
  `,
  // Hover and selection colours are restated because the base edge's own styles are scoped to it.
  styles: `
    ng-diagram-base-edge:hover:not(.selected):not(.temporary) {
      --edge-stroke: var(--ngd-default-edge-stroke-hover);
      --edge-label-border-color: var(--ngd-default-edge-stroke-hover);
    }
    ng-diagram-base-edge.selected {
      --edge-stroke: var(--ngd-default-edge-stroke-selected);
      --edge-label-border-color: var(--ngd-default-edge-stroke-selected);
    }
  `,
})
export class ModelMapEdgeComponent implements NgDiagramEdgeTemplate<ModelMapEdgeData> {
  readonly edge = input.required<Edge<ModelMapEdgeData>>();

  protected readonly label = computed(() => this.edge().data?.label);
}
