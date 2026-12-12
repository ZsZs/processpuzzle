import { describe, expect, it } from 'vitest';
import { connectionsOf, MODEL_MAP_EDGE_TYPE, MODEL_MAP_NODE_TYPE, toDiagramEdges, toDiagramNodes } from './model-map-graph';
import { ModelMap } from './model-reference.service';

const node = (kind: string, key: string, label = key) => ({ id: `${kind}:${key}`, kind, key, label });
const MAP: ModelMap = {
  nodes: [node('entity', 'order', 'Order'), node('rule', 'r1', 'Total'), node('state-machine', 'order', 'Order flow')],
  edges: [
    { id: 'rule:r1|context|entity:order', source: 'rule:r1', target: 'entity:order', relation: 'context' },
    { id: 'state-machine:order|governs|entity:order', source: 'state-machine:order', target: 'entity:order', relation: 'governs' },
  ],
  unresolvedEdges: 0,
  failedContributors: 0,
};

describe('toDiagramNodes', () => {
  it('turns every element into a typed node carrying it', () => {
    const nodes = toDiagramNodes(MAP);

    expect(nodes.map((n) => [n.id, n.kind, n.type])).toEqual([
      ['entity:order', 'entity', MODEL_MAP_NODE_TYPE],
      ['rule:r1', 'rule', MODEL_MAP_NODE_TYPE],
      ['state-machine:order', 'state-machine', MODEL_MAP_NODE_TYPE],
    ]);
    expect(nodes[0].data).toEqual({ element: MAP.nodes[0], label: 'Order' });
  });
});

describe('toDiagramEdges', () => {
  it('labels each edge through the translator and routes it right to left', () => {
    const edges = toDiagramEdges(MAP.edges, (relation) => relation.toUpperCase());

    expect(edges[0]).toMatchObject({ source: 'rule:r1', target: 'entity:order', type: MODEL_MAP_EDGE_TYPE, data: { label: 'CONTEXT' }, sourcePort: 'port-right', targetPort: 'port-left' });
  });
});

describe('connectionsOf', () => {
  it('splits what an element names from what names it', () => {
    const entity = connectionsOf(MAP, 'entity:order');
    const rule = connectionsOf(MAP, 'rule:r1');

    expect(entity.outgoing).toEqual([]);
    expect(entity.incoming.map((c) => [c.relation, c.element.id])).toEqual([
      ['context', 'rule:r1'],
      ['governs', 'state-machine:order'],
    ]);
    expect(rule.outgoing.map((c) => [c.relation, c.element.id])).toEqual([['context', 'entity:order']]);
    expect(rule.incoming).toEqual([]);
  });

  it('is empty for an element nothing touches', () => {
    expect(connectionsOf(MAP, 'nope')).toEqual({ outgoing: [], incoming: [] });
  });
});
