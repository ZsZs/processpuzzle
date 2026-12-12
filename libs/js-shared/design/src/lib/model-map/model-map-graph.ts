import { ModelerGraphEdge, ModelerGraphNode } from '../modeler-shell';
import { ModelMap, ModelMapEdge, ModelMapNode } from './model-reference.service';

export const MODEL_MAP_NODE_TYPE = 'model-map-element';
export const MODEL_MAP_EDGE_TYPE = 'model-map-relation';

export interface ModelMapNodeData {
  readonly element: ModelMapNode;
  readonly label: string;
}

export interface ModelMapEdgeData {
  readonly label: string;
}

/** A node as the canvas draws it: the shell's minimum plus what ng-diagram needs. */
export interface ModelMapDiagramNode extends ModelerGraphNode {
  readonly type: typeof MODEL_MAP_NODE_TYPE;
  readonly data: ModelMapNodeData;
}

export interface ModelMapDiagramEdge extends ModelerGraphEdge {
  readonly type: typeof MODEL_MAP_EDGE_TYPE;
  readonly data: ModelMapEdgeData;
  readonly sourcePort: string;
  readonly targetPort: string;
}

/** Laid out left to right, so an edge leaves a node's right side and enters the next one's left. */
const SOURCE_PORT = 'port-right';
const TARGET_PORT = 'port-left';

/** The map's nodes with a placeholder position; `ModelerLayoutService` decides the real one. */
export function toDiagramNodes(map: ModelMap): ModelMapDiagramNode[] {
  return map.nodes.map((element) => ({ id: element.id, kind: element.kind, type: MODEL_MAP_NODE_TYPE, position: { x: 0, y: 0 }, data: { element, label: element.label } }));
}

/** `relationLabel` turns a relation into the text printed on the edge — the page translates it. */
export function toDiagramEdges(edges: readonly ModelMapEdge[], relationLabel: (relation: string) => string): ModelMapDiagramEdge[] {
  return edges.map((edge) => ({
    id: edge.id,
    source: edge.source,
    target: edge.target,
    type: MODEL_MAP_EDGE_TYPE,
    data: { label: relationLabel(edge.relation) },
    sourcePort: SOURCE_PORT,
    targetPort: TARGET_PORT,
  }));
}

/** Everything one element touches, for the property panel: who it names and who names it. */
export interface ModelMapConnections {
  readonly outgoing: readonly { relation: string; element: ModelMapNode }[];
  readonly incoming: readonly { relation: string; element: ModelMapNode }[];
}

export function connectionsOf(map: ModelMap, id: string): ModelMapConnections {
  const byId = new Map(map.nodes.map((node) => [node.id, node]));
  const outgoing: { relation: string; element: ModelMapNode }[] = [];
  const incoming: { relation: string; element: ModelMapNode }[] = [];
  for (const edge of map.edges) {
    const isOutgoing = edge.source === id;
    if (!isOutgoing && edge.target !== id) continue;
    const other = byId.get(isOutgoing ? edge.target : edge.source);
    if (other) (isOutgoing ? outgoing : incoming).push({ relation: edge.relation, element: other });
  }
  return { outgoing, incoming };
}
