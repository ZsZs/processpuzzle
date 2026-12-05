import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it } from 'vitest';
import { ReplayClock } from '../../domain/replay-clock';
import { replayTranslations } from '../../test-translations';
import { ReplayControlsComponent } from './replay-controls.component';

describe('ReplayControlsComponent', () => {
  let fixture: ComponentFixture<ReplayControlsComponent>;
  let clock: ReplayClock;
  let wall: number;
  const query = <T extends HTMLElement>(id: string) => fixture.nativeElement.querySelector(`[data-testid="${id}"]`) as T;

  beforeEach(() => {
    wall = 0;
    clock = new ReplayClock(() => wall);
    clock.setRange(60_000, 660_000);
    TestBed.configureTestingModule({ imports: [ReplayControlsComponent], providers: [provideTranslocoTesting({ translations: replayTranslations() })] });
    fixture = TestBed.createComponent(ReplayControlsComponent);
    fixture.componentRef.setInput('clock', clock);
    fixture.componentRef.setInput('timeZero', 120_000);
    fixture.detectChanges();
  });

  it('shows the time against the zero of the scene', () => {
    expect(query('replay-time').textContent).toBe('-01:00 / 09:00');
    clock.seek(180_000);
    fixture.detectChanges();
    expect(query('replay-time').textContent).toBe('01:00 / 09:00');
  });

  it('plays and pauses through the clock and says which it will do', () => {
    expect(query('replay-play').getAttribute('aria-label')).toBe('Play');
    query('replay-play').click();
    fixture.detectChanges();
    expect(clock.playing()).toBe(true);
    expect(query('replay-play').getAttribute('aria-label')).toBe('Pause');
    query('replay-play').click();
    expect(clock.playing()).toBe(false);
  });

  it('seeks from the scrubber and sets the speed from the select', () => {
    const scrubber = query<HTMLInputElement>('replay-scrubber');
    expect(Number(scrubber.min)).toBe(60_000);
    expect(Number(scrubber.max)).toBe(660_000);
    scrubber.value = '300000';
    scrubber.dispatchEvent(new Event('input'));
    expect(clock.time()).toBe(300_000);

    const speed = query<HTMLSelectElement>('replay-speed');
    expect(Array.from(speed.options).map((o) => o.text)).toEqual(['1×', '5×', '15×', '30×', '60×']);
    speed.value = '30';
    speed.dispatchEvent(new Event('change'));
    expect(clock.speed()).toBe(30);
  });

  it('emits fit, and follow only when it can', () => {
    let fits = 0;
    let follows = 0;
    fixture.componentInstance.fit.subscribe(() => fits++);
    fixture.componentInstance.followToggle.subscribe(() => follows++);
    query('replay-fit').click();
    expect(fits).toBe(1);
    expect(query<HTMLButtonElement>('replay-follow').disabled).toBe(true);
    fixture.componentRef.setInput('canFollow', true);
    fixture.detectChanges();
    query('replay-follow').click();
    expect(follows).toBe(1);
    fixture.componentRef.setInput('following', true);
    fixture.detectChanges();
    expect(query('replay-follow').getAttribute('aria-pressed')).toBe('true');
    expect(query('replay-follow').getAttribute('aria-label')).toBe('Stop following');
  });
});
