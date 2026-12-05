import { ReplayClock } from '../domain/replay-clock';
import { Bounds, Point2, ReplayScene } from '../domain/scene.types';
import { ActorSample, emptySample, TrackCursor, sampleTrack } from '../domain/track';
import { easeView, fitBounds, OrientationMode, panBy, upBearingFor, ViewState, Viewport, worldToScreen, zoomAt } from '../domain/view';
import { BUILTIN_GLYPHS, builtinLayers } from './builtin-layers';
import { TileCache } from './tile-layers';
import { ReplayFrame, ReplayGlyph, ReplayLayer } from './replay-layer';

/** Samples further apart than this many median intervals (at least {@link MIN_GAP_MS}) are drawn as a guess. */
export const GAP_FACTOR = 5;
export const MIN_GAP_MS = 5000;
export const HIT_RADIUS_PX = 12;
const EASE = 0.2;
const SETTLE_PX = 0.5;

export interface ReplayRendererOptions {
  canvas: HTMLCanvasElement;
  scene: ReplayScene;
  clock: ReplayClock;
  /** Extra layers; one with a built-in's id replaces it. */
  layers?: readonly ReplayLayer[];
  glyphs?: readonly ReplayGlyph[];
  trailSeconds?: number;
  /** A map background under the scene: tile URL template with `{z}`, `{x}`, `{y}`, and the attribution it requires. Needs a geo scene. */
  background?: { urlTemplate: string; attribution: string };
  /** Runs the loop outside Angular's zone: `ngZone.runOutsideAngular`. */
  runOutside?: <T>(fn: () => T) => T;
  requestFrame?: (callback: () => void) => number;
  cancelFrame?: (handle: number) => void;
}

export type ViewMode = 'free' | 'follow' | 'fit';

/**
 * Draws a {@link ReplayScene} on a canvas, once per animation frame, at the clock's time.
 *
 * It is plain TypeScript with no change detection: Angular owns the controls, this owns the canvas. While the clock
 * is paused nothing is redrawn unless something changed (a seek, a pan, a selection …): every setter calls
 * {@link invalidate}. The widget calls {@link resize} from its `ResizeObserver` and forwards pointer input to
 * {@link panBy}, {@link zoomAt} and {@link hitTest}.
 */
export class ReplayRenderer {
  private readonly ctx: CanvasRenderingContext2D;
  private readonly layers: ReplayLayer[];
  private readonly hidden = new Set<string>();
  private readonly samples: ActorSample[];
  private readonly cursors: TrackCursor[];
  private readonly gapMs: number[];
  private readonly cursorPoint: Point2 = { x: 0, y: 0 };
  private viewport: Viewport = { width: 1, height: 1 };
  private dpr = 1;
  private view: ViewState = { cx: 0, cy: 0, scale: 1, upBearing: 0 };
  private fitTarget?: ViewState;
  private mode: ViewMode = 'free';
  private followId?: string;
  private selectedId?: string;
  private highlightIds: ReadonlySet<string> = new Set();
  private compareId?: string;
  private trailMs: number;
  private directionSeriesId?: string;
  private dirty = true;
  private handle?: number;
  private lastTime = Number.NaN;

  constructor(private readonly options: ReplayRendererOptions) {
    const context = options.canvas.getContext('2d');
    if (!context) throw new Error('A 2D canvas context is not available.');
    this.ctx = context;
    const glyphs = new Map<string, ReplayGlyph>([...BUILTIN_GLYPHS, ...(options.glyphs ?? [])].map((g) => [g.id, g]));
    const origin = options.scene.origin;
    const background =
      options.background && origin
        ? { urlTemplate: options.background.urlTemplate, attribution: options.background.attribution, origin, cache: new TileCache(() => this.invalidate()) }
        : undefined;
    const merged = new Map<string, ReplayLayer>([...builtinLayers(glyphs, background), ...(options.layers ?? [])].map((l) => [l.id, l]));
    this.layers = [...merged.values()].sort((a, b) => a.order - b.order);
    const { actors } = options.scene;
    this.samples = actors.map(() => emptySample());
    this.cursors = actors.map(() => ({ index: 0 }));
    this.gapMs = actors.map((a) => Math.max(MIN_GAP_MS, a.medianIntervalMs * GAP_FACTOR));
    this.trailMs = (options.trailSeconds ?? 60) * 1000;
  }

  // region lifecycle
  /** Starts the frame loop, after drawing once at once, so there is no blank frame and the first click has positions to hit. */
  start(): void {
    if (this.handle !== undefined) return;
    this.render(this.options.clock.now());
    const run = this.options.runOutside ?? ((fn) => fn());
    const request = this.options.requestFrame ?? ((cb) => requestAnimationFrame(cb));
    const loop = () => {
      this.frame();
      this.handle = request(loop);
    };
    run(() => {
      this.handle = request(loop);
    });
  }

  stop(): void {
    if (this.handle === undefined) return;
    (this.options.cancelFrame ?? ((h) => cancelAnimationFrame(h)))(this.handle);
    this.handle = undefined;
  }

  /** One iteration of the loop: advances the clock, eases the view, and draws when something is due. */
  frame(): void {
    const time = this.options.clock.tick();
    const moving = this.easeTowardsTarget(time);
    if (this.dirty || moving || time !== this.lastTime) this.render(time);
  }

  /** Sizes the canvas to a CSS size at a device pixel ratio, and keeps the view's center. */
  resize(width: number, height: number, dpr = 1): void {
    this.viewport = { width: Math.max(1, width), height: Math.max(1, height) };
    this.dpr = dpr;
    this.options.canvas.width = Math.round(this.viewport.width * dpr);
    this.options.canvas.height = Math.round(this.viewport.height * dpr);
    this.invalidate();
  }
  // endregion

  // region view
  getView(): ViewState {
    return this.view;
  }

  getMode(): ViewMode {
    return this.mode;
  }

  /** Shows the whole scene, or just the actors present now, under the current rotation. */
  fit(animate = true): void {
    this.mode = 'fit';
    this.followId = undefined;
    this.fitTarget = fitBounds(this.presentBounds(this.options.clock.now()), this.viewport, this.view.upBearing);
    if (!animate) this.view = this.fitTarget;
    this.invalidate();
  }

  /** Keeps an actor in the center, at the current zoom. Stops following when the actor is not on the scene. */
  follow(actorId: string | undefined): void {
    this.followId = actorId;
    this.mode = actorId ? 'follow' : 'free';
    this.fitTarget = undefined;
    this.invalidate();
  }

  /** Zoom and rotation are set; `scale` is pixels per metre. */
  setView(view: Partial<ViewState>): void {
    this.view = { ...this.view, ...view };
    this.invalidate();
  }

  /** A drag of the user: stops following and fitting. */
  panBy(dx: number, dy: number): void {
    this.toFree();
    this.view = panBy(this.view, this.viewport, dx, dy);
    this.invalidate();
  }

  /** A wheel or pinch of the user around a screen point; keeps following, since follow only moves the center. */
  zoomAt(factor: number, sx: number, sy: number): void {
    if (this.mode === 'fit') this.toFree();
    this.view = this.mode === 'follow' ? { ...this.view, scale: zoomAt(this.view, this.viewport, factor, this.viewport.width / 2, this.viewport.height / 2).scale } : zoomAt(this.view, this.viewport, factor, sx, sy);
    this.invalidate();
  }

  setOrientation(mode: OrientationMode | undefined, angle?: number, seriesId?: string): void {
    const series = this.options.scene.series.find((s) => s.id === seriesId) ?? this.options.scene.series[0];
    this.view = { ...this.view, upBearing: upBearingFor(mode, angle, series) };
    this.invalidate();
  }
  // endregion

  // region state
  select(actorId: string | undefined): void {
    this.selectedId = actorId;
    this.invalidate();
  }

  highlight(actorIds: Iterable<string>): void {
    this.highlightIds = new Set(actorIds);
    this.invalidate();
  }

  /** The actor compared with the selected one, or none. */
  setCompare(actorId: string | undefined): void {
    this.compareId = actorId;
    this.invalidate();
  }

  setTrailSeconds(seconds: number): void {
    this.trailMs = Math.max(0, seconds) * 1000;
    this.invalidate();
  }

  setDirectionSeries(seriesId: string | undefined): void {
    this.directionSeriesId = seriesId;
    this.invalidate();
  }

  setLayerVisible(layerId: string, visible: boolean): void {
    if (visible) this.hidden.delete(layerId);
    else this.hidden.add(layerId);
    this.invalidate();
  }

  /** The ids of the layers, in drawing order, for a layer toggle in the controls. */
  layerIds(): string[] {
    return this.layers.map((l) => l.id);
  }

  invalidate(): void {
    this.dirty = true;
  }
  // endregion

  /** The actor nearest to a screen point within {@link HIT_RADIUS_PX}, or undefined. Uses the last drawn positions. */
  hitTest(sx: number, sy: number): string | undefined {
    let best: string | undefined;
    let bestDistance = HIT_RADIUS_PX;
    this.options.scene.actors.forEach((actor, k) => {
      const sample = this.samples[k];
      if (!sample.present) return;
      const p = worldToScreen(this.view, this.viewport, sample.x, sample.y, this.cursorPoint);
      const d = Math.hypot(p.x - sx, p.y - sy);
      if (d <= bestDistance) {
        best = actor.id;
        bestDistance = d;
      }
    });
    return best;
  }

  /** The position of an actor at the last drawn frame, for the compare readout. */
  sampleOf(actorId: string): ActorSample | undefined {
    const k = this.options.scene.actors.findIndex((a) => a.id === actorId);
    return k < 0 ? undefined : this.samples[k];
  }

  /** Draws the scene at `time` now, whatever the loop is doing. */
  render(time: number): void {
    this.sampleAll(time);
    const { ctx, viewport } = this;
    ctx.setTransform(this.dpr, 0, 0, this.dpr, 0, 0);
    ctx.clearRect(0, 0, viewport.width, viewport.height);
    const frame = this.makeFrame(time);
    for (const layer of this.layers) {
      if (this.hidden.has(layer.id)) continue;
      ctx.save();
      layer.draw(ctx, frame);
      ctx.restore();
    }
    this.dirty = false;
    this.lastTime = time;
  }

  private makeFrame(time: number): ReplayFrame {
    const view = this.view;
    const viewport = this.viewport;
    return {
      scene: this.options.scene,
      time,
      view,
      viewport,
      samples: this.samples,
      selectedId: this.selectedId,
      highlightIds: this.highlightIds,
      compareId: this.compareId,
      pixelRatio: this.dpr,
      trailMs: this.trailMs,
      directionSeriesId: this.directionSeriesId,
      toScreen: (x, y, out) => worldToScreen(view, viewport, x, y, out),
    };
  }

  private sampleAll(time: number): void {
    this.options.scene.actors.forEach((actor, k) => sampleTrack(actor.track, time, this.samples[k], this.gapMs[k], this.cursors[k]));
  }

  private toFree(): void {
    this.mode = 'free';
    this.followId = undefined;
    this.fitTarget = undefined;
  }

  /** Moves the view a step towards a follow or fit target. True while it is still moving. */
  private easeTowardsTarget(time: number): boolean {
    if (this.mode === 'follow' && this.followId) {
      const k = this.options.scene.actors.findIndex((a) => a.id === this.followId);
      const sample = k < 0 ? undefined : sampleTrack(this.options.scene.actors[k].track, time, emptySample(), Number.POSITIVE_INFINITY);
      if (!sample?.present) return false;
      const before = this.view;
      this.view = easeView(this.view, { ...this.view, cx: sample.x, cy: sample.y }, EASE);
      return Math.hypot(this.view.cx - before.cx, this.view.cy - before.cy) * this.view.scale > 0.01;
    }
    if (this.mode === 'fit' && this.fitTarget) {
      this.view = easeView(this.view, this.fitTarget, EASE);
      const settled = Math.hypot(this.view.cx - this.fitTarget.cx, this.view.cy - this.fitTarget.cy) * this.view.scale < SETTLE_PX && Math.abs(Math.log(this.view.scale / this.fitTarget.scale)) < 0.002;
      if (settled) {
        this.view = this.fitTarget;
        this.fitTarget = undefined;
        this.mode = 'free';
      }
      return true;
    }
    return false;
  }

  private presentBounds(time: number): Bounds {
    const probe = emptySample();
    let minX = Infinity;
    let minY = Infinity;
    let maxX = -Infinity;
    let maxY = -Infinity;
    for (const actor of this.options.scene.actors) {
      if (!sampleTrack(actor.track, time, probe, Number.POSITIVE_INFINITY).present) continue;
      minX = Math.min(minX, probe.x);
      minY = Math.min(minY, probe.y);
      maxX = Math.max(maxX, probe.x);
      maxY = Math.max(maxY, probe.y);
    }
    return Number.isFinite(minX) ? { minX, minY, maxX, maxY } : this.options.scene.bounds;
  }
}
