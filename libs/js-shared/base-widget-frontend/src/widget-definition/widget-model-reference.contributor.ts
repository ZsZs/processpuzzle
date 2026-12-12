import { inject, Injectable, Provider } from '@angular/core';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { MODEL_ELEMENT_KINDS, MODEL_REFERENCE_CONTRIBUTORS, type ModelReferenceContributor, type ModelReferenceEdge, type ModelReferences, readAllPages } from '@processpuzzle/util';
import { WidgetDefinition } from './widget-definition';
import { WidgetDefinitionService } from './widget-definition.service';

const ENTITY_PORT_TYPES: readonly string[] = ['ENTITY_REF', 'ENTITY_COLLECTION'];

/**
 * Tells the model map which widgets the organization has defined and which entities they take and give.
 *
 * A node per widget definition, keyed by its id, and a `uses` edge to each entity an `ENTITY_REF` or
 * `ENTITY_COLLECTION` port declares, translated from its free-text name to the definition code. The widgets
 * the platform ships are code, not definitions, and have nothing to say about the organization's model.
 */
@Injectable({ providedIn: 'root' })
export class WidgetModelReferenceContributor implements ModelReferenceContributor {
  private readonly widgets = inject(WidgetDefinitionService);
  private readonly definitions = inject(EntityDefinitionRegistry);

  async references(): Promise<ModelReferences> {
    const widgets = await readAllPages<WidgetDefinition>((page) => this.widgets.findAll(page));
    const edges: ModelReferenceEdge[] = [];
    for (const widget of widgets) {
      const ports = [...(widget.inputPorts ?? []), ...(widget.outputPorts ?? [])];
      const entityTypes = ports.filter((port) => ENTITY_PORT_TYPES.includes(port.type) && port.entityType).map((port) => port.entityType as string);
      for (const entityType of new Set(entityTypes)) {
        edges.push({ from: { kind: MODEL_ELEMENT_KINDS.widget, key: widget.id }, to: { kind: MODEL_ELEMENT_KINDS.entity, key: await this.definitions.codeOf(entityType) }, relation: 'uses' });
      }
    }
    return {
      nodes: widgets.map((widget) => ({ kind: MODEL_ELEMENT_KINDS.widget, key: widget.id, label: widget.name || widget.id, description: widget.description, definitionId: widget.id })),
      edges,
    };
  }
}

export function provideWidgetModelReferences(): Provider[] {
  return [{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: WidgetModelReferenceContributor, multi: true }];
}
