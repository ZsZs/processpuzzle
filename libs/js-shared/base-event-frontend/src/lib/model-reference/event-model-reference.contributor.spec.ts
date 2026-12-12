import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { EventDefinition, EventKind, EventParameter, EventParameterType } from '../domain/event-definition';
import { EventDefinitionService } from '../domain/event-definition.service';
import { EventModelReferenceContributor } from './event-model-reference.contributor';

function contributorFor(events: EventDefinition[]): EventModelReferenceContributor {
  TestBed.configureTestingModule({ providers: [{ provide: EventDefinitionService, useValue: { findAll: () => of(events) } }] });
  return TestBed.inject(EventModelReferenceContributor);
}

describe('EventModelReferenceContributor', () => {
  it('links a SYSTEM event to its subject entity', async () => {
    const { nodes, edges } = await contributorFor([new EventDefinition({ id: 'OrderCreatedEvent', name: 'Order created', subjectType: 'order' })]).references();

    expect(nodes[0]).toMatchObject({ kind: 'event', key: 'OrderCreatedEvent', label: 'Order created' });
    expect(edges).toEqual([{ from: { kind: 'event', key: 'OrderCreatedEvent' }, to: { kind: 'entity', key: 'order' }, relation: 'raised by' }]);
  });

  it('links the entities its ENTITY_REF parameters name, and only those', async () => {
    const { edges } = await contributorFor([
      new EventDefinition({
        id: 'Shipped',
        kind: EventKind.MESSAGE,
        parameters: [new EventParameter({ name: 'order', type: EventParameterType.ENTITY_REF, entityType: 'order' }), new EventParameter({ name: 'note', type: EventParameterType.STRING })],
      }),
    ]).references();

    expect(edges).toEqual([{ from: { kind: 'event', key: 'Shipped' }, to: { kind: 'entity', key: 'order' }, relation: 'carries' }]);
  });
});
