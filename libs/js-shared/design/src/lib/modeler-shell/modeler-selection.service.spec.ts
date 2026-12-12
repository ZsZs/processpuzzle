import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { ModelerSelectionService } from './modeler-selection.service';

describe('ModelerSelectionService', () => {
  it('holds the selection until it is cleared', () => {
    TestBed.configureTestingModule({ providers: [ModelerSelectionService] });
    const service = TestBed.inject(ModelerSelectionService);
    expect(service.selection()).toBeUndefined();

    service.select({ kind: 'entity', id: 'order', data: { a: 1 } });
    expect(service.selection()).toEqual({ kind: 'entity', id: 'order', data: { a: 1 } });

    service.clear();
    expect(service.selection()).toBeUndefined();
  });
});
