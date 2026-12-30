import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { describe, expect, it, vi } from 'vitest';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { BaseEntityStatusbarService } from '../base-statusbar/base-entity-statusbar.service';
import { WorkingContextCrumbsComponent } from './working-context-crumbs.component';
import { WorkingContextService } from './working-context.service';

const raceContext = {
  name: 'race',
  id: 'r1',
  definition: { name: 'race', entityName: 'Race', display: { label: '{{name}}' } },
  descriptor: new BaseEntityDescriptor({ attrDescriptors: [], entityName: 'Race' }),
  entity: { id: 'r1', name: 'Spring Cup' },
  url: '/ctx/race/r1',
};

const lapContext = { ...raceContext, name: 'lap', id: 'l1', definition: { ...raceContext.definition, name: 'lap', entityName: 'Lap' }, entity: { id: 'l1', name: 'Lap 3' } };

/**
 * The status bar's strategy is stubbed to show no contexts (the entity strategy's answer). The crumbs must not follow it:
 * a host that is not a status bar hands them their contexts, and they show exactly those.
 */
function setup(active: unknown[], strategyContexts: unknown[] = []) {
  const service = { active: signal(active), statusbarHostedByShell: signal(false), clear: vi.fn(), stateAttributeOf: () => undefined, stateOf: () => undefined, firing: signal(false) };
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      provideTranslocoTesting({ translations: {} }),
      { provide: WorkingContextService, useValue: service },
      { provide: BaseEntityStatusbarService, useValue: { breadcrumb: () => ({ contexts: () => strategyContexts, crumbs: () => [] }) } },
      { provide: MatDialog, useValue: { open: vi.fn() } },
    ],
  });
  const fixture: ComponentFixture<WorkingContextCrumbsComponent> = TestBed.createComponent(WorkingContextCrumbsComponent);
  return { fixture, host: fixture.nativeElement as HTMLElement };
}

describe('WorkingContextCrumbsComponent', () => {
  it('shows the contexts it is given, whatever the status bar strategy says', () => {
    const { fixture, host } = setup([], []);
    fixture.componentRef.setInput('contexts', [raceContext, lapContext]);
    fixture.detectChanges();

    expect(host.querySelectorAll('[data-testid="race-context-crumb"]')).toHaveLength(1);
    expect(host.textContent).toContain('Spring Cup');
    expect(host.textContent).toContain('Lap 3');
  });

  it('shows the active contexts of the application when it is given none', () => {
    const { fixture, host } = setup([raceContext]);
    fixture.detectChanges();

    expect(host.textContent).toContain('Spring Cup');
  });

  it('shows nothing when it is given no contexts and none is active', () => {
    const { fixture, host } = setup([]);
    fixture.componentRef.setInput('contexts', []);
    fixture.detectChanges();

    expect(host.querySelector('[data-testid="race-context-crumb"]')).toBeNull();
    expect(host.textContent?.trim()).toBe('');
  });
});
