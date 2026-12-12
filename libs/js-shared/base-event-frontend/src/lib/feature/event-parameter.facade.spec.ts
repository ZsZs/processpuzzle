import { TestBed } from '@angular/core/testing';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { beforeEach, describe, expect, it } from 'vitest';
import { EventParameter } from '../domain/event-definition';
import { EventParameterFacade } from './event-parameter.facade';

describe('EventParameterFacade', () => {
  let facade: EventParameterFacade;

  beforeEach(() => {
    // The facade's embedded collection service reads the entity service root from the runtime configuration.
    TestBed.configureTestingModule({
      providers: [EventParameterFacade, { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { ENTITY_SERVICE_ROOT: 'http://localhost:8080/organizations/acme' } } }],
    });
    facade = TestBed.inject(EventParameterFacade);
  });

  it('registers under the entity name the embedded route and the transloco scope derive from', () => {
    expect(facade.entityType).toBe(EventParameter);
    expect(facade.entityName).toBe('Event Parameter');
  });

  it('hands out the embedded descriptor', () => {
    expect(facade.descriptor.isEmbedded).toBe(true);
    expect(facade.descriptor.componentParents).toEqual(['Event Definition']);
  });
});
