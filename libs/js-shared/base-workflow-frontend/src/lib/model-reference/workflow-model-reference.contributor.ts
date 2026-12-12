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
 * - `works on` — the entity, document or widget behind each declared artifact. An entity is stored as free
 *   text, its name or its code, and is translated to the code; a document is named by its slug and a widget by
 *   its id, the keys those features contribute. A name that matches no element keeps its text and the
 *   collector drops the edge;
 * - `extends` — the workflow it builds on.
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
      for (const target of [...eventTargetsOf(workflow), ...(await this.artifactTargetsOf(workflow, artifactsById))]) targets.set(`${target.kind}|${target.key}|${target.relation}`, target);
      for (const { relation, ...to } of targets.values()) edges.push({ from: { kind: MODEL_ELEMENT_KINDS.workflow, key: workflow.id }, to, relation });
    }
    return {
      nodes: workflows.map((workflow) => ({ kind: MODEL_ELEMENT_KINDS.workflow, key: workflow.id, label: workflow.name || workflow.id, description: workflow.description, definitionId: workflow.id })),
      edges,
    };
  }

  /** What the workflow's declared artifacts are: the entity, document or widget each names, as the node it would be. */
  private async artifactTargetsOf(workflow: Workflow, artifactsById: ReadonlyMap<string, ArtifactDefinition>): Promise<Target[]> {
    const targets: Target[] = [];
    for (const use of workflow.artifacts) {
      const artifact = artifactsById.get(use.artifactDefinitionId);
      const kind = artifact?.artifactType ? ARTIFACT_KINDS[artifact.artifactType] : undefined;
      if (!kind || !artifact?.artifactTypeId) continue;
      const key = kind === MODEL_ELEMENT_KINDS.entity ? await this.definitions.codeOf(artifact.artifactTypeId) : artifact.artifactTypeId;
      targets.push({ kind, key, relation: 'works on' });
    }
    return targets;
  }
}

/** Which kind of map element each artifact type names. */
const ARTIFACT_KINDS: Record<ArtifactType, string> = {
  [ArtifactType.ENTITY]: MODEL_ELEMENT_KINDS.entity,
  [ArtifactType.DOCUMENT]: MODEL_ELEMENT_KINDS.document,
  [ArtifactType.WIDGET]: MODEL_ELEMENT_KINDS.widget,
};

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
