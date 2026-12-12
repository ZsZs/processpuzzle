import { Component, signal } from '@angular/core';
import { ComponentFixture } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { setUpTranslocoTestBed } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it } from 'vitest';
import { ModelerShellComponent } from './modeler-shell.component';

@Component({
  standalone: true,
  imports: [ModelerShellComponent],
  template: `
    <pp-modeler-shell [showTools]="showTools()" [showProperties]="showProperties()">
      <button ppModelerToolbar>save</button>
      <span ppModelerFilter>filter</span>
      <span ppModelerTools>palette</span>
      <span class="the-canvas">canvas</span>
      <span ppModelerProperties>panel</span>
    </pp-modeler-shell>
  `,
})
class HostComponent {
  showTools = signal(true);
  showProperties = signal(true);
}

describe('ModelerShellComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  const text = (testId: string): string => fixture.debugElement.query(By.css(`[data-testid="${testId}"]`))?.nativeElement.textContent ?? '';

  beforeEach(async () => {
    const result = await setUpTranslocoTestBed(HostComponent, { translations: { en: {} } });
    fixture = result.fixture;
  });

  it('projects each slot into its region', () => {
    expect(text('modeler-tools')).toContain('palette');
    expect(text('modeler-canvas')).toContain('canvas');
    expect(text('modeler-properties')).toContain('panel');
    expect(fixture.nativeElement.querySelector('.toolbar').textContent).toContain('save');
    expect(fixture.nativeElement.querySelector('.filter').textContent).toContain('filter');
  });

  it('collapses and reopens the side panels', () => {
    const toggle = fixture.debugElement.query(By.css('[data-testid="modeler-tools-toggle"]'));

    toggle.nativeElement.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.tools .content').hidden).toBe(true);
    expect(fixture.nativeElement.querySelector('.tools').classList).toContain('collapsed');

    toggle.nativeElement.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.tools .content').hidden).toBe(false);
  });

  it('leaves out a panel the modeler does not use', () => {
    fixture.componentInstance.showTools.set(false);
    fixture.componentInstance.showProperties.set(false);
    fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="modeler-tools"]'))).toBeNull();
    expect(fixture.debugElement.query(By.css('[data-testid="modeler-properties"]'))).toBeNull();
    expect(text('modeler-canvas')).toContain('canvas');
  });
});
