import { TestBed } from '@angular/core/testing';
import { MODEL_REFERENCE_CONTRIBUTORS, type ModelReferenceContributor, type ModelReferences } from '@processpuzzle/util';
import { describe, expect, it } from 'vitest';
import { ModelReferenceService } from './model-reference.service';

const contributor = (references: ModelReferences): ModelReferenceContributor => ({ references: () => Promise.resolve(references) });
const failing: ModelReferenceContributor = { references: () => Promise.reject(new Error('backend down')) };

function serviceWith(...contributors: ModelReferenceContributor[]): ModelReferenceService {
  TestBed.configureTestingModule({ providers: contributors.map((useValue) => ({ provide: MODEL_REFERENCE_CONTRIBUTORS, useValue, multi: true })) });
  return TestBed.inject(ModelReferenceService);
}

const entity = (key: string) => ({ kind: 'entity', key, label: key });

describe('ModelReferenceService', () => {
  it('joins the contributions of several features', async () => {
    const map = await serviceWith(
      contributor({ nodes: [entity('order')], edges: [] }),
      contributor({ nodes: [{ kind: 'rule', key: 'r1', label: 'Rule' }], edges: [{ from: { kind: 'rule', key: 'r1' }, to: { kind: 'entity', key: 'order' }, relation: 'context' }] }),
    ).collect();

    expect(map.nodes.map((node) => node.id)).toEqual(['entity:order', 'rule:r1']);
    expect(map.edges).toEqual([{ id: 'rule:r1|context|entity:order', source: 'rule:r1', target: 'entity:order', relation: 'context' }]);
    expect(map.unresolvedEdges).toBe(0);
  });

  it('keeps the first contribution of an element and one copy of an edge', async () => {
    const edge = { from: { kind: 'entity', key: 'a' }, to: { kind: 'entity', key: 'b' }, relation: 'references' };
    const map = await serviceWith(
      contributor({ nodes: [{ ...entity('a'), label: 'First' }, entity('b')], edges: [edge, edge] }),
      contributor({ nodes: [{ ...entity('a'), label: 'Second' }], edges: [edge] }),
    ).collect();

    expect(map.nodes).toHaveLength(2);
    expect(map.nodes[0].label).toBe('First');
    expect(map.edges).toHaveLength(1);
  });

  it('counts and drops an edge to an element nobody contributed', async () => {
    const map = await serviceWith(contributor({ nodes: [entity('a')], edges: [{ from: { kind: 'entity', key: 'a' }, to: { kind: 'entity', key: 'ghost' }, relation: 'references' }] })).collect();

    expect(map.edges).toEqual([]);
    expect(map.unresolvedEdges).toBe(1);
  });

  it('still maps what the others reported when one contributor fails', async () => {
    const map = await serviceWith(failing, contributor({ nodes: [entity('a')], edges: [] })).collect();

    expect(map.nodes).toHaveLength(1);
    expect(map.failedContributors).toBe(1);
  });

  it('maps nothing when no feature contributes', async () => {
    TestBed.configureTestingModule({});

    expect(await TestBed.inject(ModelReferenceService).collect()).toEqual({ nodes: [], edges: [], unresolvedEdges: 0, failedContributors: 0 });
  });
});
