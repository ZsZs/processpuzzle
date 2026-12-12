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
      const from = { kind: MODEL_ELEMENT_KINDS.workflow, key: workflow.id };
      const seen = new Set<string>();
      const add = (kind: string, key: string | undefined, relation: string): void => {
        const id = `${kind}|${key}|${relation}`;
        if (!key || seen.has(id)) return;
        seen.add(id);
        edges.push({ from, to: { kind, key }, relation });
      };
      if (workflow.extends) add(MODEL_ELEMENT_KINDS.workflow, workflow.extends, 'extends');
      for (const start of workflow.startEvents) {
        if (start.startType === WorkflowStartConditionType.TRIGGERING_EVENT) add(MODEL_ELEMENT_KINDS.event, start.eventType, 'started by');
      }
      for (const event of workflow.events) {
        add(MODEL_ELEMENT_KINDS.event, event.eventDefinitionId, event.direction === EventDirection.THROW ? 'throws' : 'catches');
      }
      for (const use of workflow.artifacts) {
        const artifact = artifactsById.get(use.artifactDefinitionId);
        if (artifact?.artifactType !== ArtifactType.ENTITY || !artifact.artifactTypeId) continue;
        const definition = await this.definitions.byName(artifact.artifactTypeId).catch(() => undefined);
        add(MODEL_ELEMENT_KINDS.entity, definition?.code ?? artifact.artifactTypeId, 'works on');
      }
    }
    return {
      nodes: workflows.map((workflow) => ({ kind: MODEL_ELEMENT_KINDS.workflow, key: workflow.id, label: workflow.name || workflow.id, description: workflow.description, definitionId: workflow.id })),
      edges,
    };
  }
}

export function provideWorkflowModelReferences(): Provider[] {
  return [{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: WorkflowModelReferenceContributor, multi: true }];
}
