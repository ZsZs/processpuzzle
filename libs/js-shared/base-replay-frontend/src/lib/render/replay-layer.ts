import { InjectionToken, Provider } from '@angular/core';
import { ActorSample } from '../domain/track';
import { Point2, ReplayActor, ReplayScene } from '../domain/scene.types';
import { ViewState, Viewport } from '../domain/view';

/** What a layer is told about the frame it draws. Layers draw in screen pixels; `toScreen` converts world metres. */
export interface ReplayFrame {
  readonly scene: ReplayScene;
  readonly time: number;
  readonly view: ViewState;
  readonly viewport: Viewport;
  /** Positions of `scene.actors`, index for index, at `time`. */
  readonly samples: readonly ActorSample[];
  readonly selectedId?: string;
  readonly highlightIds: ReadonlySet<string>;
  /** The actor the user compares with the selected one; none when not comparing. */
  readonly compareId?: string;
  /** Device pixels per CSS pixel; the layers that set their own transform scale by it. */
  readonly pixelRatio: number;
  readonly trailMs: number;
  /** The series whose value the direction arrow shows; the first series when absent. */
  readonly directionSeriesId?: string;
  toScreen(x: number, y: number, out?: Point2): Point2;
}

/**
 * One thing drawn on the canvas, in `order` (lowest first). The built-in layers sit at 0 (tiles), 10 (features),
 * 20 (trails), 30 (compare), 40 (actors), 50 (labels) and 60 (direction arrow); an application registers its own
 * with {@link provideReplayLayer} and picks a number between them.
 *
 * `draw` runs every frame, so it must not allocate per actor or per point if it can be avoided.
 */
export interface ReplayLayer {
  readonly id: string;
  readonly order: number;
  draw(ctx: CanvasRenderingContext2D, frame: ReplayFrame): void;
}

export interface GlyphStyle {
  readonly color: string;
  readonly sizePx: number;
  readonly selected: boolean;
  readonly highlighted: boolean;
  /** The position is a guess across a gap in the data. */
  readonly stale: boolean;
}

/**
 * The shape of one actor. `draw` is called with the canvas already translated to the actor and rotated so that up
 * is its heading; it draws around (0, 0), at most `style.sizePx` across.
 */
export interface ReplayGlyph {
  readonly id: string;
  draw(ctx: CanvasRenderingContext2D, actor: ReplayActor, style: GlyphStyle): void;
}

export const REPLAY_LAYERS = new InjectionToken<ReplayLayer[]>('REPLAY_LAYERS');
export const REPLAY_GLYPHS = new InjectionToken<ReplayGlyph[]>('REPLAY_GLYPHS');

/** Adds a layer to every replay widget of the application. A layer with a built-in's id replaces that one. */
export function provideReplayLayer(layer: ReplayLayer): Provider {
  return { provide: REPLAY_LAYERS, useValue: layer, multi: true };
}

/** Adds an actor shape, which an actor selects by its `glyph` name. A glyph with a built-in's id replaces that one. */
export function provideReplayGlyph(glyph: ReplayGlyph): Provider {
  return { provide: REPLAY_GLYPHS, useValue: glyph, multi: true };
}
