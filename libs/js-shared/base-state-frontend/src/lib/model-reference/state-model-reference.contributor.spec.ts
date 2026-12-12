import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { StateMachineDefinition } from '../domain/definition/state-machine-definition';
import { StateMachineDefinitionService } from '../domain/definition/state-machine-definition.service';
import { StateModelReferenceContributor } from './state-model-reference.contributor';

describe('StateModelReferenceContributor', () => {
  it('reports a machine per governed entity, with a governs edge', async () => {
    TestBed.configureTestingModule({ providers: [{ provide: StateMachineDefinitionService, useValue: { findAll: () => of([new StateMachineDefinition({ entityName: 'order', name: 'Order flow', id: 'm1' })]) } }] });

    const { nodes, edges } = await TestBed.inject(StateModelReferenceContributor).references();

    expect(nodes).toEqual([{ kind: 'state-machine', key: 'order', label: 'Order flow', description: undefined, definitionId: 'm1' }]);
    expect(edges).toEqual([{ from: { kind: 'state-machine', key: 'order' }, to: { kind: 'entity', key: 'order' }, relation: 'governs' }]);
  });

  it('labels an unnamed machine with its entity', async () => {
    TestBed.configureTestingModule({ providers: [{ provide: StateMachineDefinitionService, useValue: { findAll: () => of([new StateMachineDefinition({ entityName: 'order' })]) } }] });

    expect((await TestBed.inject(StateModelReferenceContributor).references()).nodes[0].label).toBe('order');
  });
});
