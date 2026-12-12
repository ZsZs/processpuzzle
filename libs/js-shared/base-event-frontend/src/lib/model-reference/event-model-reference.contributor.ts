import { inject, Injectable, Provider } from '@angular/core';
import { MODEL_ELEMENT_KINDS, MODEL_REFERENCE_CONTRIBUTORS, type ModelReferenceContributor, type ModelReferenceEdge, type ModelReferences, readAllPages } from '@processpuzzle/util';
import { EventDefinition, EventParameterType } from '../domain/event-definition';
import { EventDefinitionService } from '../domain/event-definition.service';

/**
 * Tells the model map which events the organization catalogues and which entities they concern.
 *
 * A node per event definition. A `raised by` edge from a SYSTEM event to the entity whose objects raise it
 * (`subjectType`, a definition code), and a `carries` edge to each entity an `ENTITY_REF` parameter names.
 * Which workflows start on or wait for an event is the workflow feature's to say.
 */
@Injectable({ providedIn: 'root' })
export class EventModelReferenceContributor implements ModelReferenceContributor {
  private readonly events = inject(EventDefinitionService);

  async references(): Promise<ModelReferences> {
    const events = await readAllPages<EventDefinition>((page) => this.events.findAll(page));
    const edges: ModelReferenceEdge[] = [];
    for (const event of events) {
      const from = { kind: MODEL_ELEMENT_KINDS.event, key: event.id };
      if (event.subjectType) edges.push({ from, to: { kind: MODEL_ELEMENT_KINDS.entity, key: event.subjectType }, relation: 'raised by' });
      for (const parameter of event.parameters) {
        if (parameter.type === EventParameterType.ENTITY_REF && parameter.entityType) edges.push({ from, to: { kind: MODEL_ELEMENT_KINDS.entity, key: parameter.entityType }, relation: 'carries' });
      }
    }
    return { nodes: events.map((event) => ({ kind: MODEL_ELEMENT_KINDS.event, key: event.id, label: event.name || event.id, description: event.description, definitionId: event.id })), edges };
  }
}

export function provideEventModelReferences(): Provider[] {
  return [{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: EventModelReferenceContributor, multi: true }];
}
