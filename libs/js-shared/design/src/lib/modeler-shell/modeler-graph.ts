/**
 * The minimum a modeler's graph has to say for the shell to filter and lay it out: an id and a kind per node,
 * and the two ends of every edge.
 *
 * Structural on purpose, so that ng-diagram's own `Node` and `Edge` — and any feature's richer node types —
 * satisfy it without conversion, while the shell itself imports nothing from ng-diagram and knows nothing of
 * the feature that supplies the graph.
 */
export interface ModelerGraphNode {
  readonly id: string;
  /** What sort of element this is (`entity`, `rule`, ...). The filter bar offers one toggle per kind. */
  readonly kind: string;
  readonly position: { x: number; y: number };
  readonly size?: { width: number; height: number };
}

export interface ModelerGraphEdge {
  readonly id: string;
  readonly source: string;
  readonly target: string;
}

/** One element kind as the filter bar offers it. */
export interface ModelerElementKind {
  readonly key: string;
  readonly label: string;
  /** Any CSS colour; shown as a swatch beside the toggle so the bar doubles as a legend. */
  readonly color?: string;
}
