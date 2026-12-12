import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { ModelerGraphEdge, ModelerGraphNode } from './modeler-graph';
import { ModelerLayoutService } from './modeler-layout.service';

const node = (id: string, x = 0, y = 0): ModelerGraphNode => ({ id, kind: 'entity', position: { x, y } });
const edge = (source: string, target: string): ModelerGraphEdge => ({ id: `${source}-${target}`, source, target });

describe('ModelerLayoutService', () => {
  let service: ModelerLayoutService;

  beforeEach(() => {
    service = TestBed.inject(ModelerLayoutService);
  });

  it('lays an unsaved graph out left to right', () => {
    const placed = service.place([node('a'), node('b')], [edge('a', 'b')]);

    expect(placed[1].position.x).toBeGreaterThan(placed[0].position.x);
  });

  it('ignores an edge to a node the graph lacks', () => {
    const placed = service.place([node('a')], [edge('a', 'ghost')]);

    expect(placed).toHaveLength(1);
  });

  it('keeps saved positions exactly and does not mutate its input', () => {
    const input = [node('a'), node('b')];
    const placed = service.place(input, [], new Map([['a', { x: 5, y: 6 }], ['b', { x: 50, y: 60 }]]));

    expect(placed.map((n) => n.position)).toEqual([{ x: 5, y: 6 }, { x: 50, y: 60 }]);
    expect(input[0].position).toEqual({ x: 0, y: 0 });
  });

  it('parks nodes the saved layout missed beneath the placed ones and moves nothing else', () => {
    const placed = service.place([node('a'), node('b'), node('c')], [], new Map([['a', { x: 10, y: 20 }]]));

    expect(placed[0].position).toEqual({ x: 10, y: 20 });
    expect(placed[1].position.y).toBeGreaterThan(80);
    expect(placed[1].position.x).toBe(10);
    expect(placed[2].position.x).toBeGreaterThan(placed[1].position.x);
    expect(placed[2].position.y).toBe(placed[1].position.y);
  });
});
