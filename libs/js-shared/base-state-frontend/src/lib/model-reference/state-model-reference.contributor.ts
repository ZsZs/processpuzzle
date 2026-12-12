import { inject, Injectable, Provider } from '@angular/core';
import { MODEL_ELEMENT_KINDS, MODEL_REFERENCE_CONTRIBUTORS, type ModelReferenceContributor, type ModelReferences, readAllPages } from '@processpuzzle/util';
import { StateMachineDefinition } from '../domain/definition/state-machine-definition';
import { StateMachineDefinitionService } from '../domain/definition/state-machine-definition.service';

/**
 * Tells the model map which state machines the organization has and which entity each governs.
 *
 * One node per machine, keyed by `entityName` — the governed entity's definition *code*, which is also the
 * machine's identity — and a `governs` edge to that entity. The machine's own states and transitions are not
 * nodes: they are the inside of one element, and the state modeler is where to read them.
 */
@Injectable({ providedIn: 'root' })
export class StateModelReferenceContributor implements ModelReferenceContributor {
  private readonly machines = inject(StateMachineDefinitionService);

  async references(): Promise<ModelReferences> {
    const machines = await readAllPages<StateMachineDefinition>((page) => this.machines.findAll(page));
    return {
      nodes: machines.map((machine) => ({ kind: MODEL_ELEMENT_KINDS.stateMachine, key: machine.entityName, label: machine.name || machine.entityName, description: machine.description, definitionId: machine.id })),
      edges: machines.map((machine) => ({ from: { kind: MODEL_ELEMENT_KINDS.stateMachine, key: machine.entityName }, to: { kind: MODEL_ELEMENT_KINDS.entity, key: machine.entityName }, relation: 'governs' })),
    };
  }
}

export function provideStateModelReferences(): Provider[] {
  return [{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: StateModelReferenceContributor, multi: true }];
}
