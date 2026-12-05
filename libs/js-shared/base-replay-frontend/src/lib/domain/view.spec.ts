import { describe, expect, it } from 'vitest';
import { buildScene } from './build-scene';
import { normalizeDeg } from './geometry';
import { sampleSeries, sourceBearing } from './series';
import {
  clampScale,
  easeView,
  fitBounds,
  MAX_SCALE,
  panBy,
  screenAngleDeg,
  screenToWorld,
  upBearingFor,
  ViewState,
  visibleBounds,
  worldToScreen,
  worldToScreenMatrix,
  zoomAt,
} from './view';

const VIEWPORT = { width: 800, height: 600 };
const NORTH_UP: ViewState = { cx: 100, cy: 50, scale: 2, upBearing: 0 };

describe('view transforms', () => {
  it('puts the center in the middle and north up, east right', () => {
    const c = worldToScreen(NORTH_UP, VIEWPORT, 100, 50);
    expect(c).toEqual({ x: 400, y: 300 });
    const ne = worldToScreen(NORTH_UP, VIEWPORT, 110, 60);
    expect(ne.x).toBeCloseTo(420);
    expect(ne.y).toBeCloseTo(280);
  });

  it('rotates so the up bearing points up', () => {
    const view = { ...NORTH_UP, upBearing: 90 };
    // East is up now: a point 10 m east of the center appears above it.
    const east = worldToScreen(view, VIEWPORT, 110, 50);
    expect(east.x).toBeCloseTo(400);
    expect(east.y).toBeCloseTo(280);
    expect(screenAngleDeg(view, 90)).toBe(0);
    expect(screenAngleDeg(view, 0)).toBe(270);
  });

  it('inverts worldToScreen and agrees with the matrix', () => {
    const view = { cx: 12, cy: -7, scale: 3.5, upBearing: 137 };
    const s = worldToScreen(view, VIEWPORT, 40, 25);
    const w = screenToWorld(view, VIEWPORT, s.x, s.y);
    expect(w.x).toBeCloseTo(40);
    expect(w.y).toBeCloseTo(25);
    const [a, b, c, d, e, f] = worldToScreenMatrix(view, VIEWPORT);
    expect(a * 40 + c * 25 + e).toBeCloseTo(s.x);
    expect(b * 40 + d * 25 + f).toBeCloseTo(s.y);
  });

  it('zooms around a screen point and clamps the scale', () => {
    const view = { cx: 0, cy: 0, scale: 1, upBearing: 30 };
    const before = screenToWorld(view, VIEWPORT, 100, 100);
    const zoomed = zoomAt(view, VIEWPORT, 4, 100, 100);
    const after = screenToWorld(zoomed, VIEWPORT, 100, 100);
    expect(zoomed.scale).toBe(4);
    expect(after.x).toBeCloseTo(before.x);
    expect(after.y).toBeCloseTo(before.y);
    expect(zoomAt(view, VIEWPORT, 1e9, 0, 0).scale).toBe(MAX_SCALE);
    expect(clampScale(0)).toBeGreaterThan(0);
  });

  it('pans so content follows the drag', () => {
    const view = { cx: 0, cy: 0, scale: 2, upBearing: 40 };
    const p = worldToScreen(view, VIEWPORT, 5, 5);
    const moved = panBy(view, VIEWPORT, 30, -20);
    const q = worldToScreen(moved, VIEWPORT, 5, 5);
    expect(q.x - p.x).toBeCloseTo(30);
    expect(q.y - p.y).toBeCloseTo(-20);
  });

  it('fits bounds with padding, in any rotation', () => {
    const bounds = { minX: -100, minY: -50, maxX: 100, maxY: 50 };
    const view = fitBounds(bounds, VIEWPORT, 0, 0);
    expect(view.scale).toBeCloseTo(4);
    expect(view.cx).toBe(0);
    const padded = fitBounds(bounds, VIEWPORT, 0, 100);
    expect(padded.scale).toBeCloseTo(3);
    const rotated = fitBounds(bounds, VIEWPORT, 90, 0);
    // Rotated a quarter turn the 200 x 100 box is 100 wide and 200 high: the height limits.
    expect(rotated.scale).toBeCloseTo(3);
    const tiny = fitBounds({ minX: 0, minY: 0, maxX: 0, maxY: 0 }, VIEWPORT, 0, 0);
    expect(tiny.scale).toBeGreaterThan(0);
    const box = visibleBounds(view, VIEWPORT);
    expect(box.minX).toBeCloseTo(-100);
    expect(box.maxY).toBeCloseTo(75);
  });

  it('eases between views', () => {
    const half = easeView({ cx: 0, cy: 0, scale: 1, upBearing: 0 }, { cx: 10, cy: 20, scale: 4, upBearing: 90 }, 0.5);
    expect(half.cx).toBe(5);
    expect(half.cy).toBe(10);
    expect(half.scale).toBeCloseTo(2);
    expect(half.upBearing).toBe(90);
  });
});

describe('series and orientation', () => {
  const scene = buildScene({
    frame: { kind: 'planar' },
    actors: [{ id: 'a', points: [{ t: 0, x: 0, y: 0 }] }],
    series: [
      { id: 'wind', convention: 'from', samples: [{ t: 0, direction: 350, magnitude: 4 }, { t: 1000, direction: 10, magnitude: 6 }] },
      { id: 'current', convention: 'to', samples: [{ t: 0, direction: 90 }] },
    ],
  });
  const [wind, current] = scene.series;

  it('samples a series, holding the ends', () => {
    expect(sampleSeries(wind, 500).direction).toBeCloseTo(0);
    expect(sampleSeries(wind, 500).magnitude).toBeCloseTo(5);
    expect(sampleSeries(wind, -5).direction).toBe(350);
    expect(sampleSeries(wind, 9999).direction).toBe(10);
  });

  it('turns a direction into the bearing it comes from', () => {
    expect(sourceBearing(wind, 200)).toBe(200);
    expect(sourceBearing(current, 90)).toBe(270);
  });

  it('picks the bearing that points up', () => {
    expect(upBearingFor('north-up', 33, wind)).toBe(0);
    expect(upBearingFor(undefined, 33, wind)).toBe(0);
    expect(upBearingFor('fixed', -90, undefined)).toBe(270);
    expect(normalizeDeg(upBearingFor('series', undefined, wind) + 0.5)).toBeCloseTo(0.5);
    expect(upBearingFor('series', undefined, current)).toBe(270);
    expect(upBearingFor('series', undefined, undefined)).toBe(0);
  });
});
