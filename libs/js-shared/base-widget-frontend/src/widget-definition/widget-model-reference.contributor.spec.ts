import { TestBed } from '@angular/core/testing';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { MODEL_REFERENCE_CONTRIBUTORS } from '@processpuzzle/util';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { InputPort, OutputPort, WidgetDefinition } from './widget-definition';
import { WidgetDefinitionService } from './widget-definition.service';
import { provideWidgetModelReferences, WidgetModelReferenceContributor } from './widget-model-reference.contributor';

function contributorFor(widgets: WidgetDefinition[]): WidgetModelReferenceContributor {
  TestBed.configureTestingModule({
    providers: [
      { provide: WidgetDefinitionService, useValue: { findAll: () => of(widgets) } },
      { provide: EntityDefinitionRegistry, useValue: { codeOf: (name: string) => Promise.resolve(name === 'Order' ? 'order' : name) } },
    ],
  });
  return TestBed.inject(WidgetModelReferenceContributor);
}

describe('WidgetModelReferenceContributor', () => {
  it('reports a node per widget definition', async () => {
    const { nodes } = await contributorFor([new WidgetDefinition({ id: 'w1', name: 'Order card', description: 'd' }), new WidgetDefinition({ id: 'w2' })]).references();

    expect(nodes).toEqual([
      { kind: 'widget', key: 'w1', label: 'Order card', description: 'd', definitionId: 'w1' },
      { kind: 'widget', key: 'w2', label: 'w2', description: undefined, definitionId: 'w2' },
    ]);
  });

  it('links the entities its entity ports name, once each, and ignores the other port types', async () => {
    const widget = new WidgetDefinition({
      id: 'w1',
      inputPorts: [new InputPort('order', 'ENTITY_REF', true, undefined, undefined, 'Order'), new InputPort('n', 'NUMBER', false, undefined, undefined, 'ignored')],
      outputPorts: [new OutputPort('lines', 'ENTITY_COLLECTION', undefined, 'Order')],
    });

    const { edges } = await contributorFor([widget]).references();

    expect(edges).toEqual([{ from: { kind: 'widget', key: 'w1' }, to: { kind: 'entity', key: 'order' }, relation: 'uses' }]);
  });

  it('copes with a widget that declares no ports', async () => {
    expect((await contributorFor([new WidgetDefinition({ id: 'w1' })]).references()).edges).toEqual([]);
  });

  it('registers itself as a contributor', () => {
    expect(provideWidgetModelReferences()).toEqual([{ provide: MODEL_REFERENCE_CONTRIBUTORS, useExisting: WidgetModelReferenceContributor, multi: true }]);
  });
});
