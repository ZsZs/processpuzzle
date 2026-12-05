import { circularMeanDeg, normalizeDeg } from './geometry';
import { Bounds, Point2, ReplaySeries } from './scene.types';

const DEG = Math.PI / 180;
export const MIN_SCALE = 0.0005;
export const MAX_SCALE = 200;

/**
 * What the viewport shows: the world point at its center (metres), the zoom (screen pixels per metre) and the
 * rotation, given as the bearing that points up on screen (0 = north-up; the wind's source bearing = wind-up).
 */
export interface ViewState {
  cx: number;
  cy: number;
  scale: number;
  upBearing: number;
}

export interface Viewport {
  width: number;
  height: number;
}

/** The canvas transform `[a, b, c, d, e, f]` (as `setTransform` takes it) from world metres to screen pixels. */
export function worldToScreenMatrix(view: ViewState, viewport: Viewport): [number, number, number, number, number, number] {
  const r = view.upBearing * DEG;
  const s = view.scale;
  const a = s * Math.cos(r);
  const c = -s * Math.sin(r);
  const b = -s * Math.sin(r);
  const d = -s * Math.cos(r);
  return [a, b, c, d, viewport.width / 2 - (a * view.cx + c * view.cy), viewport.height / 2 - (b * view.cx + d * view.cy)];
}

export function worldToScreen(view: ViewState, viewport: Viewport, x: number, y: number, out: Point2 = { x: 0, y: 0 }): Point2 {
  const r = view.upBearing * DEG;
  const dx = x - view.cx;
  const dy = y - view.cy;
  out.x = viewport.width / 2 + view.scale * (dx * Math.cos(r) - dy * Math.sin(r));
  out.y = viewport.height / 2 - view.scale * (dx * Math.sin(r) + dy * Math.cos(r));
  return out;
}

export function screenToWorld(view: ViewState, viewport: Viewport, sx: number, sy: number): Point2 {
  const r = view.upBearing * DEG;
  const u = (sx - viewport.width / 2) / view.scale;
  const v = (viewport.height / 2 - sy) / view.scale;
  return { x: view.cx + u * Math.cos(r) + v * Math.sin(r), y: view.cy - u * Math.sin(r) + v * Math.cos(r) };
}

/** The screen angle, clockwise from up, at which to draw something heading `bearing` in the world. */
export function screenAngleDeg(view: ViewState, bearing: number): number {
  return normalizeDeg(bearing - view.upBearing);
}

export function clampScale(scale: number): number {
  return Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale));
}

/** The view zoomed by `factor` around a screen point, which keeps showing the same world point. */
export function zoomAt(view: ViewState, viewport: Viewport, factor: number, sx: number, sy: number): ViewState {
  const anchor = screenToWorld(view, viewport, sx, sy);
  const scale = clampScale(view.scale * factor);
  const zoomed = { ...view, scale };
  const moved = screenToWorld(zoomed, viewport, sx, sy);
  return { ...zoomed, cx: view.cx + anchor.x - moved.x, cy: view.cy + anchor.y - moved.y };
}

/** The view moved so the content follows a drag of `(dx, dy)` screen pixels. */
export function panBy(view: ViewState, viewport: Viewport, dx: number, dy: number): ViewState {
  const center = screenToWorld(view, viewport, viewport.width / 2 - dx, viewport.height / 2 - dy);
  return { ...view, cx: center.x, cy: center.y };
}

/** A view showing all of `bounds` under the given rotation, with `padding` pixels to spare on every side. */
export function fitBounds(bounds: Bounds, viewport: Viewport, upBearing: number, padding = 32): ViewState {
  const r = upBearing * DEG;
  const corners = [
    [bounds.minX, bounds.minY],
    [bounds.maxX, bounds.minY],
    [bounds.minX, bounds.maxY],
    [bounds.maxX, bounds.maxY],
  ];
  const us = corners.map(([x, y]) => x * Math.cos(r) - y * Math.sin(r));
  const vs = corners.map(([x, y]) => x * Math.sin(r) + y * Math.cos(r));
  const extentU = Math.max(Math.max(...us) - Math.min(...us), 1);
  const extentV = Math.max(Math.max(...vs) - Math.min(...vs), 1);
  const usableW = Math.max(viewport.width - 2 * padding, 1);
  const usableH = Math.max(viewport.height - 2 * padding, 1);
  return {
    cx: (bounds.minX + bounds.maxX) / 2,
    cy: (bounds.minY + bounds.maxY) / 2,
    scale: clampScale(Math.min(usableW / extentU, usableH / extentV)),
    upBearing,
  };
}

/** The world-space bounding box of what the viewport shows, rotation included. */
export function visibleBounds(view: ViewState, viewport: Viewport): Bounds {
  const corners = [
    screenToWorld(view, viewport, 0, 0),
    screenToWorld(view, viewport, viewport.width, 0),
    screenToWorld(view, viewport, 0, viewport.height),
    screenToWorld(view, viewport, viewport.width, viewport.height),
  ];
  return {
    minX: Math.min(...corners.map((p) => p.x)),
    minY: Math.min(...corners.map((p) => p.y)),
    maxX: Math.max(...corners.map((p) => p.x)),
    maxY: Math.max(...corners.map((p) => p.y)),
  };
}

/** Moves a view part of the way towards a target, for eased follow and fit; `f = 1` jumps. Rotation is not eased. */
export function easeView(from: ViewState, to: ViewState, f: number): ViewState {
  const logScale = Math.log(from.scale) + (Math.log(to.scale) - Math.log(from.scale)) * f;
  return { cx: from.cx + (to.cx - from.cx) * f, cy: from.cy + (to.cy - from.cy) * f, scale: Math.exp(logScale), upBearing: to.upBearing };
}

export type OrientationMode = 'north-up' | 'fixed' | 'series';

/**
 * The bearing to put up on screen. `series` puts up where the series' quantity *comes from* — wind-up for a wind
 * series — averaged over the whole series, so the view does not swing with every shift. Falls back to north-up
 * when the series is missing.
 */
export function upBearingFor(mode: OrientationMode | undefined, angle: number | undefined, series: ReplaySeries | undefined): number {
  if (mode === 'fixed') return normalizeDeg(angle ?? 0);
  if (mode !== 'series' || !series) return 0;
  const mean = circularMeanDeg(series.direction);
  if (!Number.isFinite(mean)) return 0;
  return series.convention === 'from' ? mean : normalizeDeg(mean + 180);
}
