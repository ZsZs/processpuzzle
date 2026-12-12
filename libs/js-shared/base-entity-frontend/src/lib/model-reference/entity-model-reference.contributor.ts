import { inject, Injectable, Provider } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { MODEL_ELEMENT_KINDS, MODEL_REFERENCE_CONTRIBUTORS, type ModelReferenceContributor, type ModelReferenceEdge, type ModelReferences } from '@processpuzzle/util';
import { isRenderable } from '../base-entity-definition/entity-definition';
import { EntityDefinitionService } from '../base-entity-definition/entity-definition.service';

/** Controls that carry a child inline or as a list of children — ownership, rather than a plain pointer. */
const CONTAINING_CONTROLS = new Set(['EMBEDDED_COMPONENTS', 'COMPONENTS']);

/**
 * Tells the model map which entities the organization defines and how they point at one another.
 *
 * A node per active entity definition, keyed by its **code** — the name every other feature stores (a state
 * machine's `entityName`, an event's `subjectType`). An edge per attribute that names another definition
 * through `linkedEntityType`: `embeds` when the attribute carries the child inline, `references` when it
 * holds a key or a list of related objects. The attribute's code is not carried; the map draws one line
 * per pair of entities, not one per attribute.
 */
@Injectable({ providedIn: 'root' })
export class EntityModelReferenceContributor implements ModelReferenceContributor {
  private readonly definitions = inject(EntityDefinitionService);

  async references(): Promise<ModelReferences> {
    const active = (await firstValueFrom(this.definitions.findAll())).filter(isRenderable);
    const nodes = active.map((definition) => ({ kind: MODEL_ELEMENT_KINDS.entity, key: definition.code, label: definition.name, description: definition.description, definitionId: definition.id }));
    const seen = new Set<string>();
    const edges: ModelReferenceEdge[] = [];
    for (const definition of active) {
      for (const attribute of definition.attributes ?? []) {
        if (!attribute.linkedEntityType) continue;
        const relation = CONTAINING_CONTROLS.has(attribute.formControlType) ? 'embeds' : 'references';
        const id = `${definition.code}|${attribute.linkedEntityType}|${relation}`;
        if (seen.has(id)) continue;
        seen.add(id);
        edges.push({ from: { kind: MODEL_ELEMENT_KINDS.entity, key: definition.code }, to: { kind: MODEL_ELEMENT_KINDS.entity, key: attribute.linkedEntityType }, relation });
      }
    }
    return { nodes, edges };
  }
}

export function provideEntityModelReferences(): Provider[] {
  return [{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: EntityModelReferenceContributor, multi: true }];
}
