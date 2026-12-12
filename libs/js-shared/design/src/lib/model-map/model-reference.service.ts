import { inject, Injectable } from '@angular/core';
import { MODEL_REFERENCE_CONTRIBUTORS, modelElementId, type ModelReferenceNode } from '@processpuzzle/util';

/** An element of the joined model: a contributed node with its map-wide id. */
export interface ModelMapNode extends ModelReferenceNode {
  readonly id: string;
}

export interface ModelMapEdge {
  readonly id: string;
  /** Ids of {@link ModelMapNode}s. */
  readonly source: string;
  readonly target: string;
  readonly relation: string;
}

/** What the contributors said, joined up. */
export interface ModelMap {
  readonly nodes: readonly ModelMapNode[];
  readonly edges: readonly ModelMapEdge[];
  /** Edges dropped because an end names no contributed element — a rule whose context is not a defined entity. */
  readonly unresolvedEdges: number;
  /** Contributors that failed; the map shows what the others reported instead of nothing. */
  readonly failedContributors: number;
}

/**
 * Asks every registered contributor what it defines and joins the answers into one graph.
 *
 * A node is identified by kind and key; the first contribution of an id wins, so two features claiming the
 * same element do not draw it twice. An edge survives only when both of its ends were contributed by someone
 * — a reference to something no feature reported cannot be drawn, and is counted rather than hidden.
 *
 * Contributors are read in parallel and independently: one whose backend is down costs the map its elements,
 * not the whole picture.
 */
@Injectable({ providedIn: 'root' })
export class ModelReferenceService {
  private readonly contributors = inject(MODEL_REFERENCE_CONTRIBUTORS, { optional: true }) ?? [];

  async collect(): Promise<ModelMap> {
    const settled = await Promise.allSettled(this.contributors.map((contributor) => contributor.references()));
    const nodes = new Map<string, ModelMapNode>();
    const wanted = new Map<string, ModelMapEdge>();
    let unresolvedEdges = 0;
    let failedContributors = 0;
    const edgesSeen = settled.flatMap((result) => {
      if (result.status === 'rejected') {
        failedContributors++;
        return [];
      }
      for (const node of result.value.nodes) {
        const id = modelElementId(node.kind, node.key);
        if (!nodes.has(id)) nodes.set(id, { ...node, id });
      }
      return result.value.edges;
    });

    for (const edge of edgesSeen) {
      const source = modelElementId(edge.from.kind, edge.from.key);
      const target = modelElementId(edge.to.kind, edge.to.key);
      if (!nodes.has(source) || !nodes.has(target)) {
        unresolvedEdges++;
        continue;
      }
      const id = `${source}|${edge.relation}|${target}`;
      if (!wanted.has(id)) wanted.set(id, { id, source, target, relation: edge.relation });
    }
    return { nodes: [...nodes.values()], edges: [...wanted.values()], unresolvedEdges, failedContributors };
  }
}
