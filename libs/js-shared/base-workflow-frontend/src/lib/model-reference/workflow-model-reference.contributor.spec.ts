import { TestBed } from '@angular/core/testing';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { MODEL_REFERENCE_CONTRIBUTORS } from '@processpuzzle/util';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { ArtifactDefinition, ArtifactType } from '../domain/definition/artifact-definition';
import { ArtifactDefinitionService } from '../domain/definition/artifact-definition.service';
import { ArtifactUse, EventDirection, EventUse, StartEvent, Workflow, WorkflowStartConditionType } from '../domain/definition/workflow';
import { WorkflowService } from '../domain/definition/workflow.service';
import { provideWorkflowModelReferences, WorkflowModelReferenceContributor } from './workflow-model-reference.contributor';

function contributorFor(workflows: Workflow[], artifacts: ArtifactDefinition[] = [], codeByName: Record<string, string> = {}): WorkflowModelReferenceContributor {
  TestBed.configureTestingModule({
    providers: [
      { provide: WorkflowService, useValue: { findAll: () => of(workflows) } },
      { provide: ArtifactDefinitionService, useValue: { findAll: () => of(artifacts) } },
      { provide: EntityDefinitionRegistry, useValue: { codeOf: (name: string) => Promise.resolve(codeByName[name] ?? name) } },
    ],
  });
  return TestBed.inject(WorkflowModelReferenceContributor);
}

const edgesOf = async (contributor: WorkflowModelReferenceContributor) => (await contributor.references()).edges.map((edge) => [edge.to.kind, edge.to.key, edge.relation]);

describe('WorkflowModelReferenceContributor', () => {
  it('reports a node per workflow, labelled by name', async () => {
    const { nodes } = await contributorFor([new Workflow({ id: 'w1', name: 'Fulfilment', description: 'd' }), new Workflow({ id: 'w2' })]).references();

    expect(nodes).toEqual([
      { kind: 'workflow', key: 'w1', label: 'Fulfilment', description: 'd', definitionId: 'w1' },
      { kind: 'workflow', key: 'w2', label: 'w2', description: undefined, definitionId: 'w2' },
    ]);
  });

  it('links a workflow to the event that starts it, and to the one it extends', async () => {
    const start = new StartEvent({ id: 's', startType: WorkflowStartConditionType.TRIGGERING_EVENT, eventType: 'OrderCreatedEvent' });
    const timed = new StartEvent({ id: 't', startType: WorkflowStartConditionType.TIME_BASED_PRECONDITION, eventType: 'ignored' });

    expect(await edgesOf(contributorFor([new Workflow({ id: 'w', extends: 'base', startEvents: [start, timed] })]))).toEqual([
      ['workflow', 'base', 'extends'],
      ['event', 'OrderCreatedEvent', 'started by'],
    ]);
  });

  it('links the events it throws and catches by direction', async () => {
    const events = [new EventUse({ id: 'a', eventDefinitionId: 'Shipped', direction: EventDirection.THROW }), new EventUse({ id: 'b', eventDefinitionId: 'Paid', direction: EventDirection.CATCH })];

    expect(await edgesOf(contributorFor([new Workflow({ id: 'w', events })]))).toEqual([
      ['event', 'Shipped', 'throws'],
      ['event', 'Paid', 'catches'],
    ]);
  });

  it('draws one edge however many times an event is used the same way', async () => {
    const use = new EventUse({ eventDefinitionId: 'Paid', direction: EventDirection.CATCH });

    expect(await edgesOf(contributorFor([new Workflow({ id: 'w', events: [use, use] })]))).toHaveLength(1);
  });

  it('links each artifact to the entity, document or widget it names', async () => {
    const artifacts = [
      new ArtifactDefinition({ id: 'a1', artifactType: ArtifactType.ENTITY, artifactTypeId: 'Order' }),
      new ArtifactDefinition({ id: 'a2', artifactType: ArtifactType.DOCUMENT, artifactTypeId: 'invoice' }),
      new ArtifactDefinition({ id: 'a3', artifactType: ArtifactType.WIDGET, artifactTypeId: 'w9' }),
      new ArtifactDefinition({ id: 'a4', artifactType: ArtifactType.ENTITY }),
    ];
    const uses = ['a1', 'a2', 'a3', 'a4', 'missing'].map((artifactDefinitionId) => new ArtifactUse({ artifactDefinitionId }));

    expect(await edgesOf(contributorFor([new Workflow({ id: 'w', artifacts: uses })], artifacts, { Order: 'order' }))).toEqual([
      ['entity', 'order', 'works on'],
      ['document', 'invoice', 'works on'],
      ['widget', 'w9', 'works on'],
    ]);
  });

  it('registers itself as a contributor', () => {
    expect(provideWorkflowModelReferences()).toEqual([{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: WorkflowModelReferenceContributor, multi: true }]);
  });
});
