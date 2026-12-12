import { Component, signal } from '@angular/core';
import { ComponentFixture } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { setUpTranslocoTestBed } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it } from 'vitest';
import { ModelerFilterState, NO_FILTER } from './modeler-filter';
import { ModelerFilterBarComponent } from './modeler-filter-bar.component';

@Component({
  standalone: true,
  imports: [ModelerFilterBarComponent],
  template: `
    <pp-modeler-filter-bar
      [kinds]="kinds"
      [state]="state()"
      focusName="Order"
      (kindToggled)="toggled.push($event)"
      (depthChanged)="depths.push($event)"
      (focusCleared)="cleared = cleared + 1"
    />
  `,
})
class HostComponent {
  kinds = [
    { key: 'entity', label: 'Entities', color: 'blue' },
    { key: 'rule', label: 'Rules' },
  ];
  state = signal<ModelerFilterState>({ ...NO_FILTER, hiddenKinds: new Set(['rule']) });
  toggled: string[] = [];
  depths: number[] = [];
  cleared = 0;
}

describe('ModelerFilterBarComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  const query = (testId: string) => fixture.debugElement.query(By.css(`[data-testid="${testId}"]`));

  beforeEach(async () => {
    fixture = (await setUpTranslocoTestBed(HostComponent, { translations: { en: {} } })).fixture;
  });

  it('shows one toggle per kind, unchecked for a hidden one', () => {
    expect(query('modeler-kind-entity').nativeElement.querySelector('input').checked).toBe(true);
    expect(query('modeler-kind-rule').nativeElement.querySelector('input').checked).toBe(false);
  });

  it('reports a toggled kind', () => {
    query('modeler-kind-rule').nativeElement.querySelector('input').click();

    expect(fixture.componentInstance.toggled).toEqual(['rule']);
  });

  it('shows no focus controls without a focus', () => {
    expect(query('modeler-focus')).toBeNull();
  });

  it('shows the focus controls and reports depth and clearing', () => {
    fixture.componentInstance.state.set({ ...NO_FILTER, focusId: 'order-id' });
    fixture.detectChanges();

    expect(query('modeler-focus').nativeElement.textContent).toContain('Order');
    const depth = query('modeler-focus-depth').nativeElement as HTMLInputElement;
    depth.value = '3';
    depth.dispatchEvent(new Event('change'));
    query('modeler-focus-clear').nativeElement.click();

    expect(fixture.componentInstance.depths).toEqual([3]);
    expect(fixture.componentInstance.cleared).toBe(1);
  });
});
