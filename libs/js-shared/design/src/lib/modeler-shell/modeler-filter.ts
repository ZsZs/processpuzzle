import { ModelerGraphEdge, ModelerGraphNode } from './modeler-graph';

/** What the user has asked the canvas to leave out: whole kinds, and everything beyond a focused element. */
export interface ModelerFilterState {
  readonly hiddenKinds: ReadonlySet<string>;
  /** The element whose surroundings are shown, or `null` for the whole graph. */
  readonly focusId: string | null;
  /** How many edges away from the focused element still count as its surroundings. */
  readonly focusDepth: number;
}

export const DEFAULT_FOCUS_DEPTH = 1;

export const NO_FILTER: ModelerFilterState = { hiddenKinds: new Set(), focusId: null, focusDepth: DEFAULT_FOCUS_DEPTH };

/**
 * The ids within `depth` edges of `focusId`, itself included. Edges count in both directions: a dependency
 * map is read as "what does this touch", not "what does this point at".
 */
export function neighbourhood(edges: readonly ModelerGraphEdge[], focusId: string, depth: number): Set<string> {
  const adjacent = new Map<string, string[]>();
  for (const edge of edges) {
    adjacent.set(edge.source, [...(adjacent.get(edge.source) ?? []), edge.target]);
    adjacent.set(edge.target, [...(adjacent.get(edge.target) ?? []), edge.source]);
  }
  const reached = new Set([focusId]);
  let frontier = [focusId];
  for (let step = 0; step < depth && frontier.length > 0; step++) {
    const next: string[] = [];
    for (const id of frontier) {
      for (const neighbour of adjacent.get(id) ?? []) {
        if (!reached.has(neighbour)) {
          reached.add(neighbour);
          next.push(neighbour);
        }
      }
    }
    frontier = next;
  }
  return reached;
}

/**
 * The part of a graph the filter lets through. A pure function, so a host can compute it from signals and
 * hand the result to its canvas; the layout then re-ranks what remains instead of leaving gaps where hidden
 * nodes were.
 *
 * Focus is resolved on the *whole* graph before kinds are hidden, so hiding a kind never cuts a path that
 * would have brought a farther element into view. The focused element itself always stays, even when its
 * own kind is hidden — dropping it would leave a focus on nothing. An edge survives only with both ends.
 */
export function applyModelerFilter<N extends ModelerGraphNode, E extends ModelerGraphEdge>(nodes: readonly N[], edges: readonly E[], state: ModelerFilterState): { nodes: N[]; edges: E[] } {
  const inFocus = state.focusId === null ? null : neighbourhood(edges, state.focusId, state.focusDepth);
  const keptNodes = nodes.filter((node) => (inFocus === null || inFocus.has(node.id)) && (!state.hiddenKinds.has(node.kind) || node.id === state.focusId));
  const keptIds = new Set(keptNodes.map((node) => node.id));
  return { nodes: keptNodes, edges: edges.filter((edge) => keptIds.has(edge.source) && keptIds.has(edge.target)) };
}
