import { inject, Injectable, Provider } from '@angular/core';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { MODEL_ELEMENT_KINDS, MODEL_REFERENCE_CONTRIBUTORS, type ModelReferenceContributor, type ModelReferenceEdge, type ModelReferences, readAllPages } from '@processpuzzle/util';
import { ArtifactDefinition, ArtifactType } from '../domain/definition/artifact-definition';
import { ArtifactDefinitionService } from '../domain/definition/artifact-definition.service';
import { EventDirection, Workflow, WorkflowStartConditionType } from '../domain/definition/workflow';
import { WorkflowService } from '../domain/definition/workflow.service';

/**
 * Tells the model map which workflows the organization has and what they react to, raise and work on.
 *
 * A node per workflow, keyed by its id, and these edges:
 * - `started by` — the catalogued event of a `TRIGGERING_EVENT` start event;
 * - `throws` / `catches` — the catalogued events its intermediate and boundary events raise and wait for;
 * - `works on` — the entity behind each declared `ENTITY` artifact. An artifact stores the entity's *name*,
 *   every other feature its *code*, so the name is translated through the entity definitions; one that names
 *   no active definition keeps its text and the collector drops the edge;
 * - `extends` — the workflow it builds on.
 *
 * `DOCUMENT` and `WIDGET` artifacts are left out until those features contribute elements to point at.
 */
@Injectable({ providedIn: 'root' })
export class WorkflowModelReferenceContributor implements ModelReferenceContributor {
  private readonly workflows = inject(WorkflowService);
  private readonly artifacts = inject(ArtifactDefinitionService);
  private readonly definitions = inject(EntityDefinitionRegistry);

  async references(): Promise<ModelReferences> {
    const [workflows, artifacts] = await Promise.all([
      readAllPages<Workflow>((page) => this.workflows.findAll(page)),
      readAllPages<ArtifactDefinition>((page) => this.artifacts.findAll(page)),
    ]);
    const artifactsById = new Map(artifacts.map((artifact) => [artifact.id, artifact]));
    const edges: ModelReferenceEdge[] = [];
    for (const workflow of workflows) {
      const targets = new Map<string, ModelReferenceEdge['to'] & { relation: string }>();
      for (const target of [...eventTargetsOf(workflow), ...(await this.entityTargetsOf(workflow, artifactsById))]) targets.set(`${target.kind}|${target.key}|${target.relation}`, target);
      for (const { relation, ...to } of targets.values()) edges.push({ from: { kind: MODEL_ELEMENT_KINDS.workflow, key: workflow.id }, to, relation });
    }
    return {
      nodes: workflows.map((workflow) => ({ kind: MODEL_ELEMENT_KINDS.workflow, key: workflow.id, label: workflow.name || workflow.id, description: workflow.description, definitionId: workflow.id })),
      edges,
    };
  }

  /** The entities behind the workflow's declared ENTITY artifacts, by code. */
  private async entityTargetsOf(workflow: Workflow, artifactsById: ReadonlyMap<string, ArtifactDefinition>): Promise<Target[]> {
    const names = workflow.artifacts.map((use) => artifactsById.get(use.artifactDefinitionId)).filter((artifact) => artifact?.artifactType === ArtifactType.ENTITY && artifact.artifactTypeId);
    const targets: Target[] = [];
    for (const artifact of names) {
      const name = artifact?.artifactTypeId as string;
      const definition = await this.definitions.byName(name).catch(() => undefined);
      targets.push({ kind: MODEL_ELEMENT_KINDS.entity, key: definition?.code ?? name, relation: 'works on' });
    }
    return targets;
  }
}

type Target = { kind: string; key: string; relation: string };

/** The workflow's own references: the one it extends, the events that start it, and those it throws and catches. */
function eventTargetsOf(workflow: Workflow): Target[] {
  const targets: Target[] = [];
  if (workflow.extends) targets.push({ kind: MODEL_ELEMENT_KINDS.workflow, key: workflow.extends, relation: 'extends' });
  for (const start of workflow.startEvents) {
    if (start.startType === WorkflowStartConditionType.TRIGGERING_EVENT && start.eventType) targets.push({ kind: MODEL_ELEMENT_KINDS.event, key: start.eventType, relation: 'started by' });
  }
  for (const event of workflow.events) {
    if (event.eventDefinitionId) targets.push({ kind: MODEL_ELEMENT_KINDS.event, key: event.eventDefinitionId, relation: event.direction === EventDirection.THROW ? 'throws' : 'catches' });
  }
  return targets;
}

export function provideWorkflowModelReferences(): Provider[] {
  return [{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: WorkflowModelReferenceContributor, multi: true }];
}
