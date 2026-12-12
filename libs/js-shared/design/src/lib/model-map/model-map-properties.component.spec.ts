import { Component, signal } from '@angular/core';
import { ComponentFixture } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { setUpTranslocoTestBed } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it } from 'vitest';
import { ModelMapConnections } from './model-map-graph';
import { ModelMapPropertiesComponent } from './model-map-properties.component';
import { ModelMapNode } from './model-reference.service';

const order: ModelMapNode = { id: 'entity:order', kind: 'entity', key: 'order', label: 'Order', description: 'A sale' };
const rule: ModelMapNode = { id: 'rule:r1', kind: 'rule', key: 'r1', label: 'Total' };
const CONNECTIONS: ModelMapConnections = { outgoing: [], incoming: [{ relation: 'context', element: rule }] };

@Component({
  standalone: true,
  imports: [ModelMapPropertiesComponent],
  template: `
    <pp-model-map-properties
      [element]="element()"
      [connections]="connections"
      [designerLink]="link"
      [kindLabel]="kindLabel"
      [relationLabel]="relationLabel"
      (focusRequested)="focused.push($event)"
      (elementChosen)="chosen.push($event)"
    />
  `,
})
class HostComponent {
  element = signal<ModelMapNode | undefined>(order);
  connections = CONNECTIONS;
  link: string | undefined = '/design/entities';
  kindLabel = (kind: string) => `kind:${kind}`;
  relationLabel = (relation: string) => `rel:${relation}`;
  focused: string[] = [];
  chosen: string[] = [];
}

describe('ModelMapPropertiesComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  const query = (testId: string) => fixture.debugElement.query(By.css(`[data-testid="${testId}"]`));

  beforeEach(async () => {
    fixture = (await setUpTranslocoTestBed(HostComponent, { translations: { en: {} } }, { providers: [provideRouter([])] })).fixture;
  });

  it('describes the selected element and links to its designer', () => {
    expect(query('model-map-selected').nativeElement.textContent).toContain('Order');
    expect(fixture.nativeElement.textContent).toContain('kind:entity · order');
    expect(fixture.nativeElement.textContent).toContain('A sale');
    expect(query('model-map-open').nativeElement.getAttribute('href')).toBe('/design/entities');
  });

  it('lists what refers to the element, by its relation', () => {
    expect(fixture.nativeElement.textContent).toContain('rel:context');
    expect(fixture.nativeElement.textContent).toContain('Total');
  });

  it('asks to focus on the element, and on a neighbour that is chosen', () => {
    query('model-map-focus').nativeElement.click();
    fixture.nativeElement.querySelector('li a').click();

    expect(fixture.componentInstance.focused).toEqual(['entity:order']);
    expect(fixture.componentInstance.chosen).toEqual(['rule:r1']);
  });

  it('only hints when nothing is selected', () => {
    fixture.componentInstance.element.set(undefined);
    fixture.detectChanges();

    expect(query('model-map-nothing-selected')).not.toBeNull();
    expect(query('model-map-selected')).toBeNull();
  });
});
