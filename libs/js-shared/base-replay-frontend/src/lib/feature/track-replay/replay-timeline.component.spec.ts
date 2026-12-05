import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it } from 'vitest';
import { ReplayEvent } from '../../domain/scene.types';
import { replayTranslations } from '../../test-translations';
import { ReplayTimelineComponent } from './replay-timeline.component';

const event = (id: string, t: number, severity: ReplayEvent['severity'] = 'info'): ReplayEvent => ({ id, t, kind: 'k', label: `Event ${id}`, actorIds: [], severity });

describe('ReplayTimelineComponent', () => {
  let fixture: ComponentFixture<ReplayTimelineComponent>;
  const markers = () => Array.from(fixture.nativeElement.querySelectorAll('[data-testid="replay-event"]')) as HTMLButtonElement[];

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ReplayTimelineComponent], providers: [provideTranslocoTesting({ translations: replayTranslations() })] });
    fixture = TestBed.createComponent(ReplayTimelineComponent);
    fixture.componentRef.setInput('start', 1000);
    fixture.componentRef.setInput('end', 2000);
  });

  it('places a marker along the range, clamped, colored by severity and named by its label', () => {
    fixture.componentRef.setInput('events', [event('a', 1250), event('b', 9999, 'warning'), event('c', 0, 'error')]);
    fixture.detectChanges();
    const [a, b, c] = markers();
    expect(a.style.left).toBe('25%');
    expect(b.style.left).toBe('100%');
    expect(c.style.left).toBe('0%');
    expect(a.getAttribute('aria-label')).toBe('Event a');
    expect(b.className).toContain('--warning');
    expect(c.className).toContain('--error');
  });

  it('puts every marker at the start of an empty range', () => {
    fixture.componentRef.setInput('end', 1000);
    fixture.componentRef.setInput('events', [event('a', 1000)]);
    fixture.detectChanges();
    expect(markers()[0].style.left).toBe('0%');
  });

  it('emits the event that was clicked', () => {
    const e = event('a', 1500);
    fixture.componentRef.setInput('events', [e]);
    fixture.detectChanges();
    let selected: ReplayEvent | undefined;
    fixture.componentInstance.eventSelected.subscribe((v) => (selected = v));
    markers()[0].click();
    expect(selected).toBe(e);
  });
});
