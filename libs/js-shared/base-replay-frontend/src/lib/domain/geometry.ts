import { Point2 } from './scene.types';

const DEG = Math.PI / 180;

/** An angle in degrees, brought into [0, 360). */
export function normalizeDeg(deg: number): number {
  const r = deg % 360;
  return r < 0 ? r + 360 : r;
}

/** Bearing from `a` to `b` in degrees clockwise from north (+y); NaN when the points coincide. */
export function bearingDeg(a: Point2, b: Point2): number {
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  if (dx === 0 && dy === 0) return Number.NaN;
  return normalizeDeg(Math.atan2(dx, dy) / DEG);
}

export function distance(a: Point2, b: Point2): number {
  return Math.hypot(b.x - a.x, b.y - a.y);
}

/** Blends two angles along the shorter arc: 350° and 10° at `f = 0.5` give 0°, not 180°. */
export function lerpAngleDeg(a: number, b: number, f: number): number {
  const delta = ((b - a + 540) % 360) - 180;
  return normalizeDeg(a + delta * f);
}

/** The circular mean of angles in degrees; NaN for none, or for angles that cancel out. */
export function circularMeanDeg(angles: ArrayLike<number>): number {
  let sx = 0;
  let sy = 0;
  let n = 0;
  for (let i = 0; i < angles.length; i++) {
    const a = angles[i];
    if (!Number.isFinite(a)) continue;
    sx += Math.sin(a * DEG);
    sy += Math.cos(a * DEG);
    n++;
  }
  if (n === 0 || Math.hypot(sx, sy) < 1e-9 * n) return Number.NaN;
  return normalizeDeg(Math.atan2(sx, sy) / DEG);
}

/**
 * Where `b` stands relative to `a`, measured along an axis given as a bearing: `along` is positive when `b` is
 * further in the axis direction, `across` when `b` is to the right of it looking along the axis.
 *
 * With the axis pointing to where the wind comes from, `along` is how far `b` is upwind of `a`; but this function
 * knows no wind, only an axis.
 */
export function separation(a: Point2, b: Point2, axisDeg: number): { along: number; across: number } {
  const ux = Math.sin(axisDeg * DEG);
  const uy = Math.cos(axisDeg * DEG);
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  return { along: dx * ux + dy * uy, across: dx * uy - dy * ux };
}
