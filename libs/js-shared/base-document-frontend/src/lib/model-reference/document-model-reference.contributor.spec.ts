import { TestBed } from '@angular/core/testing';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { MODEL_REFERENCE_CONTRIBUTORS } from '@processpuzzle/util';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { Document, DocumentInputPort, DocumentOutputPort, PortType } from '../domain/base-document';
import { BaseDocumentService } from '../domain/base-document.service';
import { DocumentModelReferenceContributor, provideDocumentModelReferences } from './document-model-reference.contributor';

function contributorFor(documents: Document[]): DocumentModelReferenceContributor {
  TestBed.configureTestingModule({
    providers: [
      { provide: BaseDocumentService, useValue: { findAll: () => of(documents) } },
      { provide: EntityDefinitionRegistry, useValue: { codeOf: (name: string) => Promise.resolve(name === 'Order' ? 'order' : name) } },
    ],
  });
  return TestBed.inject(DocumentModelReferenceContributor);
}

const document = (init: Partial<Document>): Document => Object.assign(new Document('d1', 'acme', 'invoice', 'Invoice'), init);

describe('DocumentModelReferenceContributor', () => {
  it('reports a node per document, keyed by slug', async () => {
    const { nodes } = await contributorFor([document({ subject: 'What we bill' })]).references();

    expect(nodes).toEqual([{ kind: 'document', key: 'invoice', label: 'Invoice', description: 'What we bill', definitionId: 'd1' }]);
  });

  it('keys a document with no slug by its id', async () => {
    const { nodes } = await contributorFor([document({ slug: '' })]).references();

    expect(nodes[0].key).toBe('d1');
  });

  it('links the entities its entity ports name, once each, and ignores the other port types', async () => {
    const inputPorts = [new DocumentInputPort('order', PortType.ENTITY_REF, true, undefined, undefined, 'Order'), new DocumentInputPort('count', PortType.NUMBER, false, undefined, undefined, 'ignored')];
    const outputPorts = [new DocumentOutputPort('lines', PortType.ENTITY_COLLECTION, undefined, 'Order'), new DocumentOutputPort('party', PortType.ENTITY_REF, undefined, 'customer')];

    const { edges } = await contributorFor([document({ inputPorts, outputPorts })]).references();

    expect(edges.map((edge) => [edge.from.key, edge.to.key, edge.relation])).toEqual([
      ['invoice', 'order', 'uses'],
      ['invoice', 'customer', 'uses'],
    ]);
  });

  it('registers itself as a contributor', () => {
    expect(provideDocumentModelReferences()).toEqual([{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: DocumentModelReferenceContributor, multi: true }]);
  });
});
