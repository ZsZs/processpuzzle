import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { of } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { provideReplaySceneLoader, ReplayDataRequest } from '../../domain/replay-data.service';
import { ReplaySceneInput } from '../../domain/scene.types';
import { fakeContext } from '../../render/test-canvas';
import { replayTranslations } from '../../test-translations';
import { ReplayClock } from '../../domain/replay-clock';
import { TrackReplayComponent } from './track-replay.component';

/**
 * A replay of one lap. The lap is the replay's scope: the container binds it, the loader reads that lap's objects,
 * and changing the lap loads the other lap from its start. These tests fix that contract at the component, with a
 * recording loader in place of the data service; the data service's own spec covers how the scope reaches a query.
 */

const START = Date.UTC(2026, 5, 1, 10);
const LAP_LOADER = 'lap-recorder';

/** One boat per lap, so the scene shows which lap was loaded. The lap is read from the scope, as a real loader would. */
function sceneFor(lap: string | undefined): ReplaySceneInput {
  if (!lap) return { frame: { kind: 'planar' }, actors: [], features: [], series: [], events: [] } as ReplaySceneInput;
  const points = Array.from({ length: 61 }, (_, i) => ({ t: START + i * 1000, x: i * 2, y: 0 }));
  return { frame: { kind: 'planar' }, actors: [{ id: `boat-${lap}`, label: lap, points }], features: [], series: [], events: [] } as ReplaySceneInput;
}

function settle(fixture: ComponentFixture<TrackReplayComponent>) {
  return (async () => {
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      await fixture.whenStable();
    }
    fixture.detectChanges();
  })();
}

describe('TrackReplayComponent — lap as scope', () => {
  let fixture: ComponentFixture<TrackReplayComponent>;
  let requests: ReplayDataRequest[];
  let rec: ReturnType<typeof fakeContext>;

  const component = () => fixture.componentInstance as unknown as { clock: ReplayClock };
  const find = (id: string) => fixture.nativeElement.querySelector(`[data-testid="${id}"]`) as HTMLElement | null;

  async function create(scope: string) {
    requests = [];
    TestBed.configureTestingModule({
      imports: [TrackReplayComponent],
      providers: [
        provideTranslocoTesting({ translations: replayTranslations() }),
        provideReplaySceneLoader({
          name: LAP_LOADER,
          load: (request) => {
            requests.push(request);
            return of(sceneFor(request.scope));
          },
        }),
      ],
    });
    fixture = TestBed.createComponent(TrackReplayComponent);
    fixture.componentRef.setInput('loader', LAP_LOADER);
    fixture.componentRef.setInput('frame', 'planar');
    fixture.componentRef.setInput('scope', scope);
    await settle(fixture);
  }

  beforeEach(() => {
    rec = fakeContext();
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(rec.ctx as never);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('hands the lap to the loader as the scope and replays that lap', async () => {
    await create('lap-3');
    expect(requests.map((request) => request.scope)).toEqual(['lap-3']);
    expect(find('replay-play')).not.toBeNull();
    expect(component().clock.range()).toEqual({ start: START, end: START + 60_000 });
  });

  it('loads the other lap when the scope changes, and starts it from its beginning', async () => {
    await create('lap-3');
    component().clock.seek(START + 10_000);

    fixture.componentRef.setInput('scope', 'lap-4');
    await settle(fixture);

    expect(requests.map((request) => request.scope)).toEqual(['lap-3', 'lap-4']);
    expect(component().clock.now()).toBe(START);
  });

  it('does not reload when the same lap is named again', async () => {
    await create('lap-3');
    fixture.componentRef.setInput('scope', 'lap-3');
    await settle(fixture);
    expect(requests).toHaveLength(1);
  });

  it('passes no scope when no lap is named, and shows nothing to replay', async () => {
    await create('');
    expect(requests.map((request) => request.scope)).toEqual([undefined]);
    expect(find('replay-empty')).not.toBeNull();
    expect(find('replay-play')).toBeNull();
  });
});
