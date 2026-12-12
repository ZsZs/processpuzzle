import { inject, Injectable, Provider } from '@angular/core';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { MODEL_ELEMENT_KINDS, MODEL_REFERENCE_CONTRIBUTORS, type ModelReferenceContributor, type ModelReferenceEdge, type ModelReferences, readAllPages } from '@processpuzzle/util';
import { BaseRule } from '../domain/base-rule';
import { BaseRuleService } from '../domain/base-rule.service';

/**
 * Tells the model map which rules the organization has and what they guard.
 *
 * A node per rule, keyed by its id. A `context` edge to the entity the rule validates — the rule stores the
 * entity's *name*, every other feature its *code*, so the name is translated through the entity definitions;
 * a context that names no active definition keeps its text and the collector drops the edge. An `extends`
 * edge to the rule it overrides.
 */
@Injectable({ providedIn: 'root' })
export class RuleModelReferenceContributor implements ModelReferenceContributor {
  private readonly rules = inject(BaseRuleService);
  private readonly definitions = inject(EntityDefinitionRegistry);

  async references(): Promise<ModelReferences> {
    const rules = await readAllPages<BaseRule>((page) => this.rules.findAll(page));
    const nodes = rules.map((rule) => ({ kind: MODEL_ELEMENT_KINDS.rule, key: rule.id, label: rule.name, description: rule.description, definitionId: rule.id }));
    const edges: ModelReferenceEdge[] = [];
    for (const rule of rules) {
      const from = { kind: MODEL_ELEMENT_KINDS.rule, key: rule.id };
      if (rule.context) {
        const definition = await this.definitions.byName(rule.context).catch(() => undefined);
        edges.push({ from, to: { kind: MODEL_ELEMENT_KINDS.entity, key: definition?.code ?? rule.context }, relation: 'context' });
      }
      if (rule.extendsRuleId) edges.push({ from, to: { kind: MODEL_ELEMENT_KINDS.rule, key: rule.extendsRuleId }, relation: 'extends' });
    }
    return { nodes, edges };
  }
}

export function provideRuleModelReferences(): Provider[] {
  return [{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: RuleModelReferenceContributor, multi: true }];
}
