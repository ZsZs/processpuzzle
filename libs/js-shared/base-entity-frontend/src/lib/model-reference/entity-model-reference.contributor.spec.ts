import { TestBed } from '@angular/core/testing';
import { MODEL_REFERENCE_CONTRIBUTORS } from '@processpuzzle/util';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { EntityAttributeDefinition, EntityDefinition } from '../base-entity-definition/entity-definition';
import { EntityDefinitionService } from '../base-entity-definition/entity-definition.service';
import { EntityModelReferenceContributor, provideEntityModelReferences } from './entity-model-reference.contributor';

const attribute = (code: string, formControlType: string, linkedEntityType?: string) => new EntityAttributeDefinition({ code, formControlType, linkedEntityType });

function contributorFor(definitions: EntityDefinition[]): EntityModelReferenceContributor {
  TestBed.configureTestingModule({ providers: [{ provide: EntityDefinitionService, useValue: { findAll: () => of(definitions) } }] });
  return TestBed.inject(EntityModelReferenceContributor);
}

describe('EntityModelReferenceContributor', () => {
  it('reports a node per active definition, keyed by code', async () => {
    const { nodes } = await contributorFor([
      new EntityDefinition({ id: '1', code: 'order', name: 'Order' }),
      new EntityDefinition({ id: '2', code: 'old', name: 'Old', status: 'DEPRECATED' }),
    ]).references();

    expect(nodes).toEqual([{ kind: 'entity', key: 'order', label: 'Order', description: undefined, definitionId: '1' }]);
  });

  it('distinguishes embedding from referencing and ignores attributes with no link', async () => {
    const { edges } = await contributorFor([
      new EntityDefinition({ code: 'order', name: 'Order', attributes: [attribute('lines', 'EMBEDDED_COMPONENTS', 'order-line'), attribute('customer', 'FOREIGN_KEY', 'customer'), attribute('note', 'TEXT')] }),
    ]).references();

    expect(edges.map((edge) => [edge.to.key, edge.relation])).toEqual([
      ['order-line', 'embeds'],
      ['customer', 'references'],
    ]);
  });

  it('draws one edge per pair however many attributes make it', async () => {
    const { edges } = await contributorFor([new EntityDefinition({ code: 'order', name: 'Order', attributes: [attribute('billTo', 'FOREIGN_KEY', 'party'), attribute('shipTo', 'FOREIGN_KEY', 'party')] })]).references();

    expect(edges).toHaveLength(1);
  });

  it('registers itself as a contributor', () => {
    expect(provideEntityModelReferences()).toEqual([{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: EntityModelReferenceContributor, multi: true }]);
  });
});
