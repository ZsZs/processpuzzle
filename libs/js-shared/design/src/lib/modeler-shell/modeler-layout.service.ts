import dagre from '@dagrejs/dagre';
import { Injectable } from '@angular/core';
import { ModelerGraphEdge, ModelerGraphNode } from './modeler-graph';

/** Used only to space the graph out: real sizes are not known until the canvas has rendered once. */
const ESTIMATED_NODE_SIZE = { width: 160, height: 60 };
const PARKING_GAP = 40;

/**
 * Gives a graph its positions: the saved ones where there are any, Dagre's for the rest.
 *
 * Nothing saved is the normal first state, so the whole graph is laid out left to right. When a saved
 * arrangement misses some nodes — elements added since it was stored — those are parked in a row beneath
 * everything placed and nothing else moves: re-running Dagre over the lot would undo every position the
 * user chose because one element appeared.
 */
@Injectable({ providedIn: 'root' })
export class ModelerLayoutService {
  /** `saved` maps node id to the stored top-left position. Never mutates its input. */
  place<N extends ModelerGraphNode>(nodes: readonly N[], edges: readonly ModelerGraphEdge[], saved: ReadonlyMap<string, { x: number; y: number }> = new Map()): N[] {
    const withSaved = nodes.map((node) => (saved.has(node.id) ? { ...node, position: saved.get(node.id) as { x: number; y: number } } : node));
    const unplaced = new Set(nodes.filter((node) => !saved.has(node.id)).map((node) => node.id));
    if (unplaced.size === 0) return withSaved;
    return unplaced.size === nodes.length ? this.layoutAll(withSaved, edges) : parkBelow(withSaved, unplaced);
  }

  private layoutAll<N extends ModelerGraphNode>(nodes: N[], edges: readonly ModelerGraphEdge[]): N[] {
    const graph = new dagre.graphlib.Graph();
    graph.setGraph({ rankdir: 'LR', nodesep: 30, ranksep: 60 });
    graph.setDefaultEdgeLabel(() => ({}));
    nodes.forEach((node) => graph.setNode(node.id, { ...(node.size ?? ESTIMATED_NODE_SIZE) }));
    // An edge to a node the graph lacks would make Dagre invent a phantom one.
    const ids = new Set(nodes.map((node) => node.id));
    edges.filter((edge) => ids.has(edge.source) && ids.has(edge.target)).forEach((edge) => graph.setEdge(edge.source, edge.target));
    dagre.layout(graph);
    return nodes.map((node) => {
      const placed = graph.node(node.id);
      const size = node.size ?? ESTIMATED_NODE_SIZE;
      // Dagre reports a centre; the canvas positions by top-left corner.
      return { ...node, position: { x: placed.x - size.width / 2, y: placed.y - size.height / 2 } };
    });
  }
}

function parkBelow<N extends ModelerGraphNode>(nodes: N[], unplaced: ReadonlySet<string>): N[] {
  const placed = nodes.filter((node) => !unplaced.has(node.id));
  const left = Math.min(...placed.map((node) => node.position.x));
  const bottom = Math.max(...placed.map((node) => node.position.y + (node.size?.height ?? ESTIMATED_NODE_SIZE.height)));
  let column = 0;
  return nodes.map((node) => {
    if (!unplaced.has(node.id)) return node;
    const position = { x: left + column * (ESTIMATED_NODE_SIZE.width + PARKING_GAP), y: bottom + PARKING_GAP };
    column++;
    return { ...node, position };
  });
}
