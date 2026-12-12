import { describe, expect, it } from 'vitest';
import { applyModelerFilter, neighbourhood, NO_FILTER } from './modeler-filter';
import { ModelerGraphEdge, ModelerGraphNode } from './modeler-graph';

const node = (id: string, kind: string): ModelerGraphNode => ({ id, kind, position: { x: 0, y: 0 } });
const edge = (source: string, target: string): ModelerGraphEdge => ({ id: `${source}-${target}`, source, target });

// a -> b -> c -> d, plus an unrelated e
const NODES = [node('a', 'entity'), node('b', 'rule'), node('c', 'entity'), node('d', 'event'), node('e', 'entity')];
const EDGES = [edge('a', 'b'), edge('b', 'c'), edge('c', 'd')];

describe('neighbourhood', () => {
  it('reaches depth edges in both directions', () => {
    expect([...neighbourhood(EDGES, 'b', 1)].sort()).toEqual(['a', 'b', 'c']);
    expect([...neighbourhood(EDGES, 'b', 2)].sort()).toEqual(['a', 'b', 'c', 'd']);
  });

  it('is the element alone when nothing touches it', () => {
    expect([...neighbourhood(EDGES, 'e', 3)]).toEqual(['e']);
  });
});

describe('applyModelerFilter', () => {
  it('lets everything through with no filter', () => {
    expect(applyModelerFilter(NODES, EDGES, NO_FILTER)).toEqual({ nodes: NODES, edges: EDGES });
  });

  it('drops hidden kinds and the edges that lose an end', () => {
    const result = applyModelerFilter(NODES, EDGES, { ...NO_FILTER, hiddenKinds: new Set(['rule']) });

    expect(result.nodes.map((n) => n.id)).toEqual(['a', 'c', 'd', 'e']);
    expect(result.edges.map((e) => e.id)).toEqual(['c-d']);
  });

  it('keeps only the focused neighbourhood', () => {
    const result = applyModelerFilter(NODES, EDGES, { ...NO_FILTER, focusId: 'c' });

    expect(result.nodes.map((n) => n.id)).toEqual(['b', 'c', 'd']);
    expect(result.edges.map((e) => e.id)).toEqual(['b-c', 'c-d']);
  });

  it('resolves focus before hiding kinds, so a hidden kind does not cut the reach', () => {
    const result = applyModelerFilter(NODES, EDGES, { hiddenKinds: new Set(['rule']), focusId: 'a', focusDepth: 2 });

    expect(result.nodes.map((n) => n.id)).toEqual(['a', 'c']);
  });

  it('keeps the focused element even when its own kind is hidden', () => {
    const result = applyModelerFilter(NODES, EDGES, { hiddenKinds: new Set(['rule']), focusId: 'b', focusDepth: 1 });

    expect(result.nodes.map((n) => n.id)).toEqual(['a', 'b', 'c']);
  });
});
