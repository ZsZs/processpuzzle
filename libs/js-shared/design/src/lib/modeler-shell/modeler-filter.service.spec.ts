import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { ModelerFilterService } from './modeler-filter.service';

describe('ModelerFilterService', () => {
  let service: ModelerFilterService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [ModelerFilterService] });
    service = TestBed.inject(ModelerFilterService);
  });

  it('starts unfiltered', () => {
    expect(service.state().hiddenKinds.size).toBe(0);
    expect(service.state().focusId).toBeNull();
    expect(service.state().focusDepth).toBe(1);
  });

  it('toggles a kind off and on', () => {
    service.toggleKind('rule');
    expect(service.state().hiddenKinds.has('rule')).toBe(true);

    service.toggleKind('rule');
    expect(service.state().hiddenKinds.has('rule')).toBe(false);
  });

  it('focuses, clamps the depth to at least one, and clears', () => {
    service.focusOn('a');
    service.setFocusDepth(0);
    expect(service.state().focusId).toBe('a');
    expect(service.state().focusDepth).toBe(1);

    service.setFocusDepth(2.7);
    expect(service.state().focusDepth).toBe(2);

    service.clearFocus();
    expect(service.state().focusId).toBeNull();
  });

  it('resets everything', () => {
    service.toggleKind('rule');
    service.focusOn('a');
    service.setFocusDepth(3);

    service.reset();

    expect(service.state()).toEqual({ hiddenKinds: new Set(), focusId: null, focusDepth: 1 });
  });
});
