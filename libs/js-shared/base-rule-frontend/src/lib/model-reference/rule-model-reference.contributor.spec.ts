import { TestBed } from '@angular/core/testing';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { BaseRule } from '../domain/base-rule';
import { BaseRuleService } from '../domain/base-rule.service';
import { RuleModelReferenceContributor } from './rule-model-reference.contributor';

function contributorFor(rules: BaseRule[], codeByName: Record<string, string>): RuleModelReferenceContributor {
  TestBed.configureTestingModule({
    providers: [
      { provide: BaseRuleService, useValue: { findAll: () => of(rules) } },
      { provide: EntityDefinitionRegistry, useValue: { byName: (name: string) => Promise.resolve(codeByName[name] ? { code: codeByName[name] } : undefined) } },
    ],
  });
  return TestBed.inject(RuleModelReferenceContributor);
}

describe('RuleModelReferenceContributor', () => {
  it('reports a node per rule', async () => {
    const { nodes } = await contributorFor([new BaseRule('r1', 'Total positive', 'd')], {}).references();

    expect(nodes).toEqual([{ kind: 'rule', key: 'r1', label: 'Total positive', description: 'd', definitionId: 'r1' }]);
  });

  it('points a rule at the entity code its context names', async () => {
    const { edges } = await contributorFor([new BaseRule('r1', 'R', undefined, 'Order')], { Order: 'order' }).references();

    expect(edges).toEqual([{ from: { kind: 'rule', key: 'r1' }, to: { kind: 'entity', key: 'order' }, relation: 'context' }]);
  });

  it('keeps the context text when no definition answers to it', async () => {
    const { edges } = await contributorFor([new BaseRule('r1', 'R', undefined, 'Mystery')], {}).references();

    expect(edges[0].to.key).toBe('Mystery');
  });

  it('adds an extends edge to the overridden rule', async () => {
    const { edges } = await contributorFor([new BaseRule('r2', 'R2', undefined, undefined, undefined, undefined, undefined, undefined, 'r1')], {}).references();

    expect(edges).toEqual([{ from: { kind: 'rule', key: 'r2' }, to: { kind: 'rule', key: 'r1' }, relation: 'extends' }]);
  });

  it('reports no rules, rather than failing, when they cannot be read', async () => {
    TestBed.configureTestingModule({
      providers: [
        { provide: BaseRuleService, useValue: { findAll: () => { throw new Error('x'); } } },
        { provide: EntityDefinitionRegistry, useValue: {} },
      ],
    });

    expect(await TestBed.inject(RuleModelReferenceContributor).references()).toEqual({ nodes: [], edges: [] });
  });
});
