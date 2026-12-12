import { inject, Injectable, Provider } from '@angular/core';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { MODEL_ELEMENT_KINDS, MODEL_REFERENCE_CONTRIBUTORS, type ModelReferenceContributor, type ModelReferenceEdge, type ModelReferences, readAllPages } from '@processpuzzle/util';
import { Document, PortType } from '../domain/base-document';
import { BaseDocumentService } from '../domain/base-document.service';

const ENTITY_PORT_TYPES: readonly PortType[] = [PortType.ENTITY_REF, PortType.ENTITY_COLLECTION];

/**
 * Tells the model map which documents the organization has and which entities they are filled from.
 *
 * A node per document, keyed by its **slug** — the stable, human-meaningful key a workflow artifact names it
 * by — and a `uses` edge to each entity an `ENTITY_REF` or `ENTITY_COLLECTION` port declares. The entity is
 * stored as free text, so it is translated through the entity definitions like every other such reference.
 *
 * Not drawn: an entity attribute that points at *a* document. That is a reference to any document, chosen per
 * record, so it names no single node. Nor the widgets a document's blocks place — block content is not part of
 * the document list, and fetching every document's content for a map would not be worth it.
 */
@Injectable({ providedIn: 'root' })
export class DocumentModelReferenceContributor implements ModelReferenceContributor {
  private readonly documents = inject(BaseDocumentService);
  private readonly definitions = inject(EntityDefinitionRegistry);

  async references(): Promise<ModelReferences> {
    const documents = await readAllPages<Document>((page) => this.documents.findAll(page));
    const from = (document: Document) => ({ kind: MODEL_ELEMENT_KINDS.document, key: document.slug || (document.id ?? '') });
    const edges: ModelReferenceEdge[] = [];
    for (const document of documents) {
      const entityTypes = [...document.inputPorts, ...document.outputPorts].filter((port) => ENTITY_PORT_TYPES.includes(port.type) && port.entityType).map((port) => port.entityType as string);
      for (const entityType of new Set(entityTypes)) {
        edges.push({ from: from(document), to: { kind: MODEL_ELEMENT_KINDS.entity, key: await this.definitions.codeOf(entityType) }, relation: 'uses' });
      }
    }
    return {
      nodes: documents.map((document) => ({ ...from(document), label: document.title || document.slug, description: document.subject ?? document.description, definitionId: document.id })),
      edges,
    };
  }
}

export function provideDocumentModelReferences(): Provider[] {
  return [{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: DocumentModelReferenceContributor, multi: true }];
}
