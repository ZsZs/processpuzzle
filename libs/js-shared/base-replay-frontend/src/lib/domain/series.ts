import { lerpAngleDeg } from './geometry';
import { ReplaySeries } from './scene.types';
import { bracketIndex } from './track';

export interface SeriesValue {
  direction: number;
  /** NaN when the series carries no magnitude. */
  magnitude: number;
}

/**
 * The series' value at `time`: blended between the bracketing samples (directions along the shorter arc), held at
 * the first value before it and at the last value after it. A reference direction is assumed to persist, unlike an
 * actor, which leaves the scene after its last sample.
 */
export function sampleSeries(series: ReplaySeries, time: number): SeriesValue {
  const { t, direction, magnitude } = series;
  const i = bracketIndex(t, time);
  if (i < 0) return { direction: direction[0], magnitude: magnitude[0] };
  if (i >= t.length - 1) return { direction: direction[i], magnitude: magnitude[i] };
  const f = (time - t[i]) / (t[i + 1] - t[i]);
  const m0 = magnitude[i];
  const m1 = magnitude[i + 1];
  return { direction: lerpAngleDeg(direction[i], direction[i + 1], f), magnitude: m0 + (m1 - m0) * f };
}

/** The direction the quantity comes from, whatever the series' convention: what an arrow's tail points at. */
export function sourceBearing(series: ReplaySeries, direction: number): number {
  return series.convention === 'from' ? direction : (direction + 180) % 360;
}
