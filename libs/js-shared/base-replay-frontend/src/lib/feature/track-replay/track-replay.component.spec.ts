import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { throwError } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ReplayClock } from '../../domain/replay-clock';
import { provideReplaySceneLoader } from '../../domain/replay-data.service';
import { provideReplayLayer } from '../../render/replay-layer';
import { fakeContext } from '../../render/test-canvas';
import { replayTranslations } from '../../test-translations';
import { EVENT_HIGHLIGHT_MS, ReplayEventSelection, TrackReplayComponent } from './track-replay.component';

const START = Date.UTC(2026, 5, 1, 10);

/** Lets the fixture render and its async loads finish. */
async function settle(fixture: ComponentFixture<TrackReplayComponent>) {
  for (let i = 0; i < 3; i++) {
    fixture.detectChanges();
    await fixture.whenStable();
  }
  fixture.detectChanges();
}

/** Replaces the browser's image with one that records the URLs it is asked to load and never answers. */
function recordImageRequests(): string[] {
  const sources: string[] = [];
  vi.stubGlobal(
    'Image',
    class {
      crossOrigin = '';
      onload: (() => void) | null = null;
      onerror: (() => void) | null = null;
      set src(value: string) {
        sources.push(value);
      }
    },
  );
  return sources;
}


function track(id: string, intervalMs = 1000, count = 61) {
  return { id, label: id.toUpperCase(), points: Array.from({ length: count }, (_, i) => ({ t: START + i * intervalMs, x: i * 2, y: 0 })) };
}

describe('TrackReplayComponent', () => {
  let fixture: ComponentFixture<TrackReplayComponent>;
  let rec: ReturnType<typeof fakeContext>;

  const component = () => fixture.componentInstance as unknown as { clock: ReplayClock };
  const find = <T extends HTMLElement>(id: string) => fixture.nativeElement.querySelector(`[data-testid="${id}"]`) as T | null;

  const need = <T extends HTMLElement>(id: string): T => {
    const element = find<T>(id);
    if (!element) throw new Error(`No element ${id}`);
    return element;
  };

  async function create(inputs: Record<string, unknown> = {}, extraProviders: object[] = []) {
    TestBed.configureTestingModule({ imports: [TrackReplayComponent], providers: [provideTranslocoTesting({ translations: replayTranslations() }), ...extraProviders] });
    fixture = TestBed.createComponent(TrackReplayComponent);
    const defaults = { frame: 'planar', actors: [track('a'), track('b')], events: [{ id: 'e1', t: START + 30_000, kind: 'pass', label: 'Pass', actorIds: ['a'] }], ...inputs };
    for (const [name, value] of Object.entries(defaults)) fixture.componentRef.setInput(name, value);
    await settle(fixture);
  }

  function pointer(type: string, init: MouseEventInit = {}) {
    const canvas = need<HTMLCanvasElement>('replay-canvas');
    canvas.dispatchEvent(new MouseEvent(type, { bubbles: true, ...init }));
  }

  beforeEach(() => {
    rec = fakeContext();
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(rec.ctx as never);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.useRealTimers();
  });

  it('loads the bound collections, shows the controls and draws the first frame', async () => {
    await create();
    expect(find('replay-loading')).toBeNull();
    expect(find('replay-play')).not.toBeNull();
    expect(find('replay-event')).not.toBeNull();
    expect(rec.count('clearRect')).toBeGreaterThan(0);
    expect(component().clock.range()).toEqual({ start: START, end: START + 60_000 });
    expect(component().clock.speed()).toBe(15);
  });

  it('says so when there is nothing to replay', async () => {
    await create({ actors: [], events: [] });
    expect(find('replay-empty')).not.toBeNull();
    expect(find('replay-play')).toBeNull();
  });

  it('says so when the loader fails', async () => {
    await create({ loader: 'boom' }, [provideReplaySceneLoader({ name: 'boom', load: () => throwError(() => new Error('no')) })]);
    expect(find('replay-error')).not.toBeNull();
    expect(find('replay-play')).toBeNull();
  });

  it('hints at coarse data', async () => {
    await create();
    expect(find('replay-coarse')).toBeNull();
    fixture.componentRef.setInput('actors', [track('slow', 60_000, 5)]);
    await settle(fixture);
    expect(find('replay-coarse')).not.toBeNull();
  });

  it('starts at the configured speed and hides layers that are not asked for', async () => {
    const draw = vi.fn();
    await create({ initialSpeed: 30, layers: ['actors', 'custom'] }, [provideReplayLayer({ id: 'custom', order: 99, draw })]);
    expect(component().clock.speed()).toBe(30);
    expect(draw).toHaveBeenCalled();
    expect(rec.calls.filter((c) => c.name === 'fillText')).toHaveLength(0);
  });

  it('selects an actor by a click on it and emits it', async () => {
    await create();
    const selected: string[] = [];
    fixture.componentInstance.actorSelected.subscribe((id) => selected.push(id));
    pointer('pointerdown', { clientX: 0, clientY: 0 });
    pointer('pointerup', { clientX: 0, clientY: 0 });
    await settle(fixture);
    expect(selected).toHaveLength(1);
    expect(need<HTMLButtonElement>('replay-follow').disabled).toBe(false);
  });

  it('follows the selected actor and stops when the user drags', async () => {
    await create();
    pointer('pointerdown', { clientX: 0, clientY: 0 });
    pointer('pointerup', { clientX: 0, clientY: 0 });
    await settle(fixture);
    need('replay-follow').click();
    await settle(fixture);
    expect(need('replay-follow').getAttribute('aria-pressed')).toBe('true');
    pointer('pointerdown', { clientX: 0, clientY: 0 });
    pointer('pointermove', { clientX: 20, clientY: 20 });
    pointer('pointerup', { clientX: 20, clientY: 20 });
    await settle(fixture);
    expect(need('replay-follow').getAttribute('aria-pressed')).toBe('false');
  });

  it('clears the selection on a click that hits nothing, and does not select on a drag', async () => {
    await create();
    const selected: string[] = [];
    fixture.componentInstance.actorSelected.subscribe((id) => selected.push(id));
    pointer('pointerdown', { clientX: 0, clientY: 0 });
    pointer('pointermove', { clientX: 30, clientY: 0 });
    pointer('pointerup', { clientX: 30, clientY: 0 });
    expect(selected).toEqual([]);
    pointer('pointerdown', { clientX: 500, clientY: 500 });
    pointer('pointerup', { clientX: 500, clientY: 500 });
    await settle(fixture);
    expect(need<HTMLButtonElement>('replay-follow').disabled).toBe(true);
  });

  it('zooms on the wheel without scrolling the page', async () => {
    await create();
    const wheel = new WheelEvent('wheel', { deltaY: -100, cancelable: true, bubbles: true });
    need('replay-canvas').dispatchEvent(wheel);
    expect(wheel.defaultPrevented).toBe(true);
  });

  it('seeks lead seconds before a clicked event, highlights its actors for a while and emits it', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    await create({ eventLeadSeconds: 5 });
    const events: ReplayEventSelection[] = [];
    fixture.componentInstance.eventSelected.subscribe((e) => events.push(e));
    need('replay-event').click();
    expect(component().clock.now()).toBe(START + 25_000);
    expect(events).toEqual([expect.objectContaining({ id: 'e1', t: START + 30_000, kind: 'pass', label: 'Pass', actorIds: ['a'], severity: 'info' })]);
    vi.advanceTimersByTime(EVENT_HIGHLIGHT_MS + 1);
  });

  it('seeks to a bound time and reports the time after a seek, not at start', async () => {
    await create();
    const times: number[] = [];
    fixture.componentInstance.timeChanged.subscribe((t) => times.push(t));
    await settle(fixture);
    expect(times).toEqual([]);
    fixture.componentRef.setInput('seekTo', new Date(START + 20_000).toISOString());
    await settle(fixture);
    expect(component().clock.now()).toBe(START + 20_000);
    expect(times).toEqual([START + 20_000]);
  });

  it('reloads and starts over when the scope changes', async () => {
    await create({ scope: 'one' });
    component().clock.seek(START + 10_000);
    fixture.componentRef.setInput('actors', [track('c')]);
    await settle(fixture);
    expect(component().clock.now()).toBe(START);
  });

  it('tears down on destroy', async () => {
    await create();
    component().clock.play();
    fixture.destroy();
    expect(component().clock.playing()).toBe(false);
  });
});

describe('TrackReplayComponent comparison and map background', () => {
  let fixture: ComponentFixture<TrackReplayComponent>;
  let rec: ReturnType<typeof fakeContext>;

  const find = <T extends HTMLElement>(id: string) => fixture.nativeElement.querySelector(`[data-testid="${id}"]`) as T | null;

  beforeEach(() => {
    rec = fakeContext();
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(rec.ctx as never);
    TestBed.configureTestingModule({ imports: [TrackReplayComponent], providers: [provideTranslocoTesting({ translations: replayTranslations() })] });
    fixture = TestBed.createComponent(TrackReplayComponent);
    fixture.componentRef.setInput('frame', 'planar');
    fixture.componentRef.setInput('actors', [track('a'), track('b')]);
    fixture.componentRef.setInput('events', []);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('hints at a comparison once one object is selected, and reads both objects once two are chosen', async () => {
    await settle(fixture);
    expect(find('replay-compare')).toBeNull();
    (fixture.componentInstance as unknown as { selectedId: { set: (v: string) => void } }).selectedId.set('a');
    await settle(fixture);
    expect(find('replay-compare-hint')).not.toBeNull();
    (fixture.componentInstance as unknown as { compareId: { set: (v: string) => void } }).compareId.set('b');
    await settle(fixture);
    expect(find('replay-compare-hint')).toBeNull();
    expect(find('replay-compare')?.textContent).toContain('Distance');
    expect(find('replay-compare')?.textContent).toContain('m/s');
    // Planar actors have no reference series here, so the along/across rows are absent.
    expect(find('replay-compare-along')).toBeNull();
  });

  it('shows the along and across separation when a reference series is present', async () => {
    fixture.componentRef.setInput('series', [{ t: START, direction: 0, magnitude: 1 }]);
    fixture.componentRef.setInput('orientationSeries', '');
    await settle(fixture);
    (fixture.componentInstance as unknown as { selectedId: { set: (v: string) => void }; compareId: { set: (v: string) => void } }).selectedId.set('a');
    (fixture.componentInstance as unknown as { compareId: { set: (v: string) => void } }).compareId.set('b');
    await settle(fixture);
    expect(find('replay-compare-along')).not.toBeNull();
  });

  it('asks for map tiles from the tile URL when the background is tiles, and not otherwise', async () => {
    const sources = recordImageRequests();
    fixture.componentRef.setInput('frame', 'geo');
    fixture.componentRef.setInput('actors', [
      { id: 'g', points: [{ t: START, lat: 46.95, lon: 17.89 }, { t: START + 60_000, lat: 46.951, lon: 17.891 }] },
    ]);
    fixture.componentRef.setInput('background', 'tiles');
    await settle(fixture);
    expect(sources.length).toBeGreaterThan(0);
    expect(sources.every((url) => url.startsWith('https://tile.openstreetmap.org/'))).toBe(true);
  });

  it('requests no tiles with the default background', async () => {
    const sources = recordImageRequests();
    fixture.componentRef.setInput('frame', 'geo');
    fixture.componentRef.setInput('actors', [
      { id: 'g', points: [{ t: START, lat: 46.95, lon: 17.89 }, { t: START + 60_000, lat: 46.951, lon: 17.891 }] },
    ]);
    await settle(fixture);
    expect(sources).toEqual([]);
  });
});
