import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { MODEL_MAP_CONFIG, ModelMapCanvasComponent } from './model-map-canvas.component';
import { MODEL_MAP_EDGE_TYPE, MODEL_MAP_NODE_TYPE, ModelMapDiagramEdge, ModelMapDiagramNode } from './model-map-graph';

const node = (id: string, x: number, y: number): ModelMapDiagramNode => ({
  id,
  kind: 'entity',
  type: MODEL_MAP_NODE_TYPE,
  position: { x, y },
  data: { element: { id, kind: 'entity', key: id, label: id }, label: id },
});
const edge: ModelMapDiagramEdge = { id: 'a-b', source: 'a', target: 'b', type: MODEL_MAP_EDGE_TYPE, data: { label: 'references' }, sourcePort: 'port-right', targetPort: 'port-left' };

describe('ModelMapCanvasComponent', () => {
  let fixture: ComponentFixture<ModelMapCanvasComponent>;
  let component: ModelMapCanvasComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [ModelMapCanvasComponent] }).compileComponents();
    fixture = TestBed.createComponent(ModelMapCanvasComponent);
    component = fixture.componentInstance;
  });

  it('builds its model from the nodes and edges it is given', () => {
    fixture.componentRef.setInput('nodes', [node('a', 0, 0), node('b', 200, 0)]);
    fixture.componentRef.setInput('edges', [edge]);
    fixture.detectChanges();

    expect(component.model().getNodes().map((n) => n.id)).toEqual(['a', 'b']);
    expect(component.model().getEdges().map((e) => [e.source, e.target])).toEqual([['a', 'b']]);
  });

  it('rebuilds when the graph it is given changes', () => {
    fixture.componentRef.setInput('nodes', [node('a', 0, 0), node('b', 200, 0)]);
    fixture.detectChanges();
    fixture.componentRef.setInput('nodes', [node('a', 0, 0)]);
    fixture.detectChanges();

    expect(component.model().getNodes().map((n) => n.id)).toEqual(['a']);
  });

  it('reports every node position', () => {
    fixture.componentRef.setInput('nodes', [node('a', 5, 6), node('b', 7, 8)]);
    fixture.detectChanges();

    expect(component.toPositions()).toEqual(
      new Map([
        ['a', { x: 5, y: 6 }],
        ['b', { x: 7, y: 8 }],
      ]),
    );
  });

  it('is read-only: no new connections, no grouping, no delete shortcuts', () => {
    expect(MODEL_MAP_CONFIG.shortcuts).toEqual([]);
    expect((MODEL_MAP_CONFIG.linking?.validateConnection as () => boolean)()).toBe(false);
    expect((MODEL_MAP_CONFIG.grouping?.canGroup as () => boolean)()).toBe(false);
  });
});
