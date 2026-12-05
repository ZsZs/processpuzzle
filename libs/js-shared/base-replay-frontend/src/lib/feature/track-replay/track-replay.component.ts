import { ChangeDetectionStrategy, Component, computed, DestroyRef, effect, ElementRef, inject, input, NgZone, output, signal, untracked, viewChild } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { provideTranslocoScope, TranslocoPipe } from '@jsverse/transloco';
import { catchError, EMPTY, map, switchMap, tap } from 'rxjs';
import { BASE_REPLAY_TRANSLOCO_ALIAS, BASE_REPLAY_TRANSLOCO_SCOPE } from '../../base-replay.i18n';
import { buildScene, toEpoch } from '../../domain/build-scene';
import { ActorMapping, EventMapping, FeatureMapping, SeriesMapping } from '../../domain/entity-mapping';
import { ReplayDataService } from '../../domain/replay-data.service';
import { ReplayClock } from '../../domain/replay-clock';
import { EventSeverity, ReplayEvent, ReplayScene } from '../../domain/scene.types';
import { compareAt, CompareReadout } from '../../domain/compare';
import { sampleSeries, sourceBearing } from '../../domain/series';
import { OrientationMode } from '../../domain/view';
import { REPLAY_GLYPHS, REPLAY_LAYERS } from '../../render/replay-layer';
import { ReplayRenderer } from '../../render/replay-renderer';
import { ReplayControlsComponent } from './replay-controls.component';
import { ReplayTimelineComponent } from './replay-timeline.component';

/** What `eventSelected` emits: the event as the scene holds it, with times in epoch ms. */
export interface ReplayEventSelection {
  id: string;
  t: number;
  endT?: number;
  kind: string;
  label: string;
  actorIds: string[];
  severity: EventSeverity;
}

/** How long the actors of a clicked event stay highlighted. */
export const EVENT_HIGHLIGHT_MS = 5000;
const DRAG_THRESHOLD_PX = 3;
const WHEEL_SENSITIVITY = 0.0015;
/**
 * The map tiles a background of `tiles` uses unless the page names its own. OpenStreetMap's public server is for
 * development: its usage policy forbids heavy use, so an application in production names its own provider.
 */
export const DEFAULT_TILE_URL = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
export const DEFAULT_TILE_ATTRIBUTION = '© OpenStreetMap contributors';

/** Median sampling intervals above this are called coarse in the data-quality hint. */
export const COARSE_INTERVAL_MS = 10_000;

type Status = 'loading' | 'ready' | 'empty' | 'error';

/**
 * The `track-replay` widget: objects moving along their traced paths, with a clock, a timeline of events and the
 * course drawn under them.
 *
 * **Data.** Each of the four sources — actors, features, series, events — comes from a collection the container bound
 * to the widget, else from a base-entity query described by its `*Source` prop; the `loader` prop can instead name a
 * scene builder an application registered. See {@link ReplayDataService}. Nothing here grants access to anything:
 * base-entity applies its own checks to every query.
 *
 * **Performance.** Angular owns the controls; the canvas is drawn by {@link ReplayRenderer}, whose loop and the
 * pointer handlers here run outside the zone, so an animation frame never triggers change detection.
 */
@Component({
  selector: 'pp-track-replay',
  standalone: true,
  imports: [ReplayControlsComponent, ReplayTimelineComponent, TranslocoPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [provideTranslocoScope({ scope: BASE_REPLAY_TRANSLOCO_SCOPE, alias: BASE_REPLAY_TRANSLOCO_ALIAS })],
  template: `
    <section class="pp-replay" [attr.aria-label]="'base_replay.title' | transloco">
      <div class="pp-replay__stage" [style.height]="height()">
        <canvas #canvas class="pp-replay__canvas" data-testid="replay-canvas"></canvas>
        @switch (status()) {
          @case ('loading') {
            <p class="pp-replay__hint" role="status" data-testid="replay-loading">{{ 'base_replay.loading' | transloco }}</p>
          }
          @case ('empty') {
            <p class="pp-replay__hint" role="status" data-testid="replay-empty">{{ 'base_replay.empty' | transloco }}</p>
          }
          @case ('error') {
            <p class="pp-replay__hint" role="alert" data-testid="replay-error">{{ 'base_replay.error' | transloco }}</p>
          }
        }
      </div>
      @if (status() === 'ready' && scene(); as current) {
        <pp-replay-controls [clock]="clock" [timeZero]="current.timeZero" [speeds]="speedList()" [canFollow]="!!selectedId()" [following]="following()" (fit)="fit()" (followToggle)="toggleFollow()" />
        <pp-replay-timeline [events]="current.events" [start]="current.start" [end]="current.end" (eventSelected)="selectEvent($event)" />
        @if (selectedId() && !compareId()) {
          <p class="pp-replay__note" data-testid="replay-compare-hint">{{ 'base_replay.compare.hint' | transloco }}</p>
        }
        @if (compareReadout(); as readout) {
          <dl class="pp-replay__compare" data-testid="replay-compare" [attr.aria-label]="'base_replay.compare.heading' | transloco">
            <dt>{{ 'base_replay.compare.distance' | transloco }}</dt>
            <dd>{{ format(readout.distance) }} m</dd>
            <dt>{{ 'base_replay.compare.bearing' | transloco }}</dt>
            <dd>{{ format(readout.bearing) }}°</dd>
            <dt>{{ 'base_replay.compare.speed' | transloco }}</dt>
            <dd>{{ format(readout.speedA) }} / {{ format(readout.speedB) }} m/s</dd>
            @if (readout.along !== undefined) {
              <dt>{{ 'base_replay.compare.along' | transloco }}</dt>
              <dd data-testid="replay-compare-along">{{ format(readout.along) }} m</dd>
              <dt>{{ 'base_replay.compare.across' | transloco }}</dt>
              <dd>{{ format(readout.across) }} m</dd>
            }
          </dl>
        }
        @if (coarse()) {
          <p class="pp-replay__note" data-testid="replay-coarse">{{ 'base_replay.coarse' | transloco }}</p>
        }
      }
    </section>
  `,
  styles: `
    :host {
      display: block;
    }
    .pp-replay__stage {
      position: relative;
      overflow: hidden;
      background: var(--pp-surface-base, #eeeeee);
    }
    .pp-replay__canvas {
      display: block;
      width: 100%;
      height: 100%;
      touch-action: none;
    }
    .pp-replay__hint {
      position: absolute;
      inset: 0;
      display: flex;
      align-items: center;
      justify-content: center;
      margin: 0;
    }
    .pp-replay__note {
      margin: 0.25rem 0;
      font-size: 0.85em;
    }
    .pp-replay__compare {
      display: grid;
      grid-template-columns: max-content auto;
      gap: 0.1rem 0.75rem;
      margin: 0.25rem 0;
      font-variant-numeric: tabular-nums;
    }
    .pp-replay__compare dt {
      font-weight: 600;
    }
    .pp-replay__compare dd {
      margin: 0;
    }
  `,
})
export class TrackReplayComponent {
  private readonly data = inject(ReplayDataService);
  private readonly zone = inject(NgZone);
  private readonly destroyRef = inject(DestroyRef);
  private readonly extraLayers = inject(REPLAY_LAYERS, { optional: true }) ?? [];
  private readonly extraGlyphs = inject(REPLAY_GLYPHS, { optional: true }) ?? [];

  // region props (every input is a prop of the widget definition; the contract spec keeps the two equal)
  /** `entities` (the default), or the name of a registered scene loader. */
  readonly loader = input<string>('entities');
  /** The value that replaces `{scope}` in the sources' queries, usually bound: the id of the race, trip or shift. */
  readonly scope = input<string>('');
  readonly frame = input<'geo' | 'planar'>('geo');
  readonly actorSource = input<ActorMapping>({});
  readonly featureSource = input<FeatureMapping>({});
  readonly seriesSource = input<SeriesMapping>({});
  readonly eventSource = input<EventMapping>({});
  /** Collections bound by the container; each replaces the query of its source. */
  readonly actors = input<unknown[] | undefined>(undefined);
  readonly features = input<unknown[] | undefined>(undefined);
  readonly series = input<unknown[] | undefined>(undefined);
  readonly events = input<unknown[] | undefined>(undefined);
  readonly orientation = input<OrientationMode>('north-up');
  readonly orientationSeries = input<string>('');
  readonly orientationAngle = input<number>(0);
  readonly trailSeconds = input<number>(60);
  readonly speeds = input<number[]>([1, 5, 15, 30, 60]);
  readonly initialSpeed = input<number>(15);
  /** The ids of the layers to draw; every layer when empty. */
  readonly layers = input<string[]>([]);
  /** Selecting an event seeks to this many seconds before it. */
  readonly eventLeadSeconds = input<number>(10);
  readonly height = input<string>('480px');
  /** `none` (the default), or `tiles` for a map under the course, which fetches tiles from `tileUrl`. Geo frames only. */
  readonly background = input<'none' | 'tiles'>('none');
  readonly tileUrl = input<string>(DEFAULT_TILE_URL);
  /** Shown on the map whenever tiles are, as the tile provider requires. */
  readonly tileAttribution = input<string>(DEFAULT_TILE_ATTRIBUTION);
  /** A time to seek to, epoch ms or ISO text: for a container that links the replay to something else. */
  readonly seekTo = input<number | string | undefined>(undefined);
  /** Ids of actors to highlight. */
  readonly highlight = input<string[]>([]);
  // endregion

  readonly actorSelected = output<string>();
  readonly eventSelected = output<ReplayEventSelection>();
  /** The time after a pause or a seek, epoch ms; never once per frame. */
  readonly timeChanged = output<number>();

  protected readonly clock = new ReplayClock();
  protected readonly status = signal<Status>('loading');
  protected readonly scene = signal<ReplayScene | undefined>(undefined);
  protected readonly selectedId = signal<string | undefined>(undefined);
  protected readonly following = signal(false);
  /** The actor compared with the selected one, chosen by shift-click. */
  protected readonly compareId = signal<string | undefined>(undefined);
  /** The designer edits the speeds as text tags, so they may arrive as strings; a value that is not a positive number is dropped. */
  protected readonly speedList = computed(() => {
    const speeds = this.speeds().map(Number).filter((speed) => speed > 0);
    return speeds.length ? speeds : [1, 5, 15, 30, 60];
  });
  /** The comparison at the clock's time. Reads the clock's published time, so it follows playback about ten times a second. */
  protected readonly compareReadout = computed<CompareReadout | undefined>(() => {
    const scene = this.scene();
    const a = this.selectedId();
    const b = this.compareId();
    if (!scene || !a || !b) return undefined;
    const time = this.clock.time();
    return compareAt(scene, a, b, time, this.referenceBearing(scene, time));
  });
  protected readonly coarse = computed(() => (this.scene()?.actors ?? []).some((actor) => actor.medianIntervalMs > COARSE_INTERVAL_MS));

  private readonly canvas = viewChild<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly renderer = signal<ReplayRenderer | undefined>(undefined);
  private highlightTimer?: ReturnType<typeof setTimeout>;
  /** The last time reported through `timeChanged`, or the time at mount, which is not a change. */
  private lastTime = Number.NaN;

  private readonly request = computed(() => ({
    loader: this.loader(),
    data: {
      scope: this.scope() || undefined,
      frame: this.frame(),
      actorSource: this.actorSource(),
      featureSource: this.featureSource(),
      seriesSource: this.seriesSource(),
      eventSource: this.eventSource(),
      actors: this.actors(),
      features: this.features(),
      series: this.series(),
      events: this.events(),
    },
  }));

  constructor() {
    toObservable(this.request)
      .pipe(
        tap(() => this.status.set('loading')),
        switchMap((request) =>
          this.data.load(request.loader, request.data).pipe(
            map((input) => buildScene(input)),
            catchError(() => {
              this.scene.set(undefined);
              this.status.set('error');
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((scene) => {
        this.selectedId.set(undefined);
        this.compareId.set(undefined);
        this.following.set(false);
        this.scene.set(scene);
        this.status.set(scene.issues.some((issue) => issue.code === 'empty-scene') ? 'empty' : 'ready');
      });

    effect((onCleanup) => {
      const scene = this.scene();
      const element = this.canvas()?.nativeElement;
      if (!scene || !element) return;
      untracked(() => this.mount(scene, element, onCleanup));
    });

    effect(() => {
      const renderer = this.renderer();
      if (!renderer) return;
      renderer.setOrientation(this.orientation(), this.orientationAngle(), this.orientationSeries() || undefined);
      renderer.setDirectionSeries(this.orientationSeries() || undefined);
    });
    effect(() => this.renderer()?.setTrailSeconds(this.trailSeconds()));
    effect(() => {
      const renderer = this.renderer();
      if (renderer) this.applyLayers(renderer, this.layers());
    });
    effect(() => this.renderer()?.select(this.selectedId()));
    effect(() => this.renderer()?.setCompare(this.compareId()));
    effect(() => this.renderer()?.highlight(this.highlight()));
    effect(() => {
      const target = this.seekTo();
      const time = toEpoch(target);
      if (this.renderer() && Number.isFinite(time)) untracked(() => this.clock.seek(time));
    });
    effect(() => {
      // Read the time only while paused, so a playing replay does not re-run this once per published tick.
      const time = this.clock.playing() ? undefined : this.clock.time();
      if (time === undefined || !this.renderer() || time === this.lastTime) return;
      this.lastTime = time;
      untracked(() => this.timeChanged.emit(time));
    });

    this.destroyRef.onDestroy(() => {
      clearTimeout(this.highlightTimer);
      this.clock.pause();
    });
  }

  protected fit(): void {
    this.renderer()?.fit(true);
    this.following.set(false);
  }

  protected toggleFollow(): void {
    const renderer = this.renderer();
    if (!renderer) return;
    const follow = !this.following() && !!this.selectedId();
    renderer.follow(follow ? this.selectedId() : undefined);
    this.following.set(follow);
  }

  /** The bearing the reference points to: the series the orientation uses, where its quantity comes from. */
  private referenceBearing(scene: ReplayScene, time: number): number | undefined {
    const series = scene.series.find((candidate) => candidate.id === this.orientationSeries()) ?? scene.series[0];
    if (!series) return undefined;
    return sourceBearing(series, sampleSeries(series, time).direction);
  }

  /** A number for the readout, or a dash when there is none. */
  protected format(value: number | undefined): string {
    return value === undefined || !Number.isFinite(value) ? '—' : value.toFixed(1);
  }

  protected selectEvent(event: ReplayEvent): void {
    const scene = this.scene();
    if (!scene) return;
    this.clock.seek(Math.max(scene.start, event.t - this.eventLeadSeconds() * 1000));
    this.renderer()?.highlight(event.actorIds);
    clearTimeout(this.highlightTimer);
    this.highlightTimer = setTimeout(() => this.renderer()?.highlight(this.highlight()), EVENT_HIGHLIGHT_MS);
    this.eventSelected.emit({ id: event.id, t: event.t, endT: event.endT, kind: event.kind, label: event.label, actorIds: [...event.actorIds], severity: event.severity });
  }

  /** Creates the renderer for a scene, wires the pointer and the size to it, and tears all of it down on cleanup. */
  private mount(scene: ReplayScene, element: HTMLCanvasElement, onCleanup: (fn: () => void) => void): void {
    this.clock.setRange(scene.start, scene.end);
    this.clock.setSpeed(this.initialSpeed());
    const renderer = new ReplayRenderer({
      canvas: element,
      scene,
      clock: this.clock,
      layers: this.extraLayers,
      glyphs: this.extraGlyphs,
      trailSeconds: this.trailSeconds(),
      runOutside: (fn) => this.zone.runOutsideAngular(fn),
      background: this.background() === 'tiles' && scene.origin ? { urlTemplate: this.tileUrl(), attribution: this.tileAttribution() } : undefined,
    });
    const measure = () => {
      const box = (element.parentElement ?? element).getBoundingClientRect();
      renderer.resize(box.width, box.height, window.devicePixelRatio || 1);
    };
    measure();
    renderer.setOrientation(this.orientation(), this.orientationAngle(), this.orientationSeries() || undefined);
    renderer.setDirectionSeries(this.orientationSeries() || undefined);
    this.applyLayers(renderer, this.layers());
    renderer.fit(false);
    this.lastTime = this.clock.time();
    this.renderer.set(renderer);

    const observer = typeof ResizeObserver === 'undefined' ? undefined : new ResizeObserver(measure);
    observer?.observe(element.parentElement ?? element);
    const detach = this.zone.runOutsideAngular(() => this.attachPointer(element, renderer));
    this.zone.runOutsideAngular(() => renderer.start());

    onCleanup(() => {
      renderer.stop();
      observer?.disconnect();
      detach();
      this.renderer.set(undefined);
    });
  }

  /** Shows the layers named, or all of them when none is named. */
  private applyLayers(renderer: ReplayRenderer, shown: readonly string[]): void {
    for (const id of renderer.layerIds()) renderer.setLayerVisible(id, shown.length === 0 || shown.includes(id));
  }

  private attachPointer(element: HTMLCanvasElement, renderer: ReplayRenderer): () => void {
    let drag: { id: number; startX: number; startY: number; lastX: number; lastY: number; moved: boolean } | undefined;
    const local = (event: { clientX: number; clientY: number }) => {
      const box = element.getBoundingClientRect();
      return { x: event.clientX - box.left, y: event.clientY - box.top };
    };
    const down = (event: PointerEvent) => {
      drag = { id: event.pointerId, startX: event.clientX, startY: event.clientY, lastX: event.clientX, lastY: event.clientY, moved: false };
      element.setPointerCapture?.(event.pointerId);
    };
    const move = (event: PointerEvent) => {
      if (!drag || drag.id !== event.pointerId) return;
      if (Math.hypot(event.clientX - drag.startX, event.clientY - drag.startY) > DRAG_THRESHOLD_PX) drag.moved = true;
      if (drag.moved) {
        renderer.panBy(event.clientX - drag.lastX, event.clientY - drag.lastY);
        if (this.following()) this.following.set(false);
      }
      drag.lastX = event.clientX;
      drag.lastY = event.clientY;
    };
    const up = (event: PointerEvent) => {
      if (!drag || drag.id !== event.pointerId) return;
      const wasClick = !drag.moved;
      drag = undefined;
      if (!wasClick) return;
      const point = local(event);
      const hit = renderer.hitTest(point.x, point.y);
      // Shift-click only ever chooses the object to compare with: on empty canvas it leaves the selection alone.
      if (event.shiftKey) {
        if (hit && this.selectedId() && hit !== this.selectedId()) this.compareId.set(hit);
        return;
      }
      this.selectedId.set(hit);
      this.compareId.set(undefined);
      if (hit) this.actorSelected.emit(hit);
    };
    const wheel = (event: WheelEvent) => {
      event.preventDefault();
      const point = local(event);
      renderer.zoomAt(Math.exp(-event.deltaY * WHEEL_SENSITIVITY), point.x, point.y);
    };
    element.addEventListener('pointerdown', down);
    element.addEventListener('pointermove', move);
    element.addEventListener('pointerup', up);
    element.addEventListener('pointercancel', up);
    element.addEventListener('wheel', wheel, { passive: false });
    return () => {
      element.removeEventListener('pointerdown', down);
      element.removeEventListener('pointermove', move);
      element.removeEventListener('pointerup', up);
      element.removeEventListener('pointercancel', up);
      element.removeEventListener('wheel', wheel);
    };
  }
}
