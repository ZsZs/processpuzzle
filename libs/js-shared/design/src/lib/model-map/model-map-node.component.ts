import { Component, computed, input } from '@angular/core';
import { NgDiagramNodeSelectedDirective, NgDiagramNodeTemplate, NgDiagramPortComponent, Node } from 'ng-diagram';
import { kindColor } from './model-map-kinds';
import { ModelMapNodeData } from './model-map-graph';

/** One element of the model: a card with a stripe in its kind's colour. */
@Component({
  selector: 'pp-model-map-node',
  standalone: true,
  imports: [NgDiagramPortComponent],
  hostDirectives: [{ directive: NgDiagramNodeSelectedDirective, inputs: ['node'] }],
  host: { '[class.ng-diagram-port-hoverable-over-node]': 'true' },
  template: `
    <div class="element" [style.border-left-color]="color()" [attr.data-testid]="'model-map-node-' + node().id" [attr.title]="node().data.element.description ?? null">
      <div class="kind" [style.color]="color()">{{ node().data.element.kind }}</div>
      <div class="label">{{ node().data.label }}</div>
    </div>
    <ng-diagram-port id="port-left" side="left" type="both" />
    <ng-diagram-port id="port-right" side="right" type="both" />
  `,
  styles: `
    .element {
      box-sizing: border-box;
      width: 160px;
      padding: 6px 10px;
      border: 1px solid #cccccc;
      border-left: 5px solid;
      border-radius: 4px;
      background: #ffffff;
      box-shadow: 0 1px 3px rgba(0, 0, 0, 0.12);
      cursor: pointer;
    }
    .kind {
      font-size: 10px;
      text-transform: uppercase;
      letter-spacing: 0.04em;
    }
    .label {
      font-size: 13px;
      overflow-wrap: anywhere;
    }
  `,
})
export class ModelMapNodeComponent implements NgDiagramNodeTemplate<ModelMapNodeData> {
  readonly node = input.required<Node<ModelMapNodeData>>();

  protected readonly color = computed(() => kindColor(this.node().data.element.kind));
}
