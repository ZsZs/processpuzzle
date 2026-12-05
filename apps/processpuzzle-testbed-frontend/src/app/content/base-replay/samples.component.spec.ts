import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideReplayWidgets, TRACK_REPLAY_WIDGET } from '@processpuzzle/base-replay';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { WidgetHostComponent } from '@processpuzzle/widgets';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { SamplesComponent } from './samples.component';

/** A 2D context that accepts every call; the replay draws on it, and the page is tested with the real widget. */
function accepting2d(): CanvasRenderingContext2D {
  return new Proxy({} as Record<string, unknown>, {
    get: (_target, name: string) => (name === 'measureText' ? () => ({ width: 0 }) : () => undefined),
    set: () => true,
  }) as unknown as CanvasRenderingContext2D;
}

/**
 * The page places the replay through the widget host, so it is tested with the real widget on a canvas that accepts
 * every call. The widget's component is fetched when first placed, so the test waits for its controls to appear.
 */
describe('SamplesComponent', () => {
  let fixture: ComponentFixture<SamplesComponent>;

  beforeEach(async () => {
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(accepting2d());
    TestBed.configureTestingModule({
      imports: [SamplesComponent],
      providers: [provideTranslocoTesting({ translations: { en: {} } }), provideReplayWidgets()],
    });
    fixture = TestBed.createComponent(SamplesComponent);
    fixture.detectChanges();
    for (let i = 0; i < 20 && !fixture.nativeElement.querySelector('[data-testid="replay-play"]'); i++) {
      await new Promise((resolve) => setTimeout(resolve, 10));
      fixture.detectChanges();
    }
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('places the track replay widget with the synthetic fleet as its props', () => {
    const host = fixture.debugElement.query(By.directive(WidgetHostComponent)).componentInstance as WidgetHostComponent;
    expect(host.widget().type).toBe(TRACK_REPLAY_WIDGET);
    expect((host.widget().props as { actors: unknown[] }).actors).toHaveLength(8);
  });

  it('shows the replay controls once the widget has loaded', () => {
    expect(fixture.nativeElement.querySelector('[data-testid="replay-play"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-testid="replay-scrubber"]')).not.toBeNull();
  });
});
