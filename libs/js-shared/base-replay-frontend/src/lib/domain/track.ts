import { bearingDeg, lerpAngleDeg } from './geometry';
import { Track } from './scene.types';

/** Below this movement between two samples, in metres, the direction of travel is noise and the last heading is kept. */
const MIN_MOVE_M = 0.5;

/** Where an actor is at one moment. Written in place by {@link sampleTrack}, so the frame loop allocates nothing. */
export interface ActorSample {
  /** False before the first sample and after the last one: the actor is not on the scene then. */
  present: boolean;
  x: number;
  y: number;
  heading: number;
  /** Speed over ground in m/s, from the bracketing samples. */
  speed: number;
  /** True when the bracketing samples are further apart than the gap threshold: the position is a guess. */
  stale: boolean;
}

export function emptySample(): ActorSample {
  return { present: false, x: 0, y: 0, heading: 0, speed: 0, stale: false };
}

/** Remembers the last bracket per track, so a playing replay finds the next one in O(1) instead of searching. */
export interface TrackCursor {
  index: number;
}

/** The index `i` with `t[i] <= time < t[i + 1]`, or -1 before the first sample; `t.length - 1` at or after the last. */
export function bracketIndex(t: Float64Array, time: number, cursor?: TrackCursor): number {
  const n = t.length;
  if (n === 0 || time < t[0]) return -1;
  if (time >= t[n - 1]) return n - 1;
  const hint = cursor?.index ?? -1;
  if (hint >= 0 && hint < n - 1) {
    if (t[hint] <= time && time < t[hint + 1]) return hint;
    if (hint + 2 < n && t[hint + 1] <= time && time < t[hint + 2]) return hint + 1;
  }
  let lo = 0;
  let hi = n - 1;
  while (hi - lo > 1) {
    const mid = (lo + hi) >> 1;
    if (t[mid] <= time) lo = mid;
    else hi = mid;
  }
  return lo;
}

/**
 * Samples a track at `time`, blending linearly between the two bracketing samples. The heading is blended along
 * the shorter arc. A track with one sample is present only at that instant.
 */
export function sampleTrack(track: Track, time: number, out: ActorSample, maxGapMs: number, cursor?: TrackCursor): ActorSample {
  const { t, x, y, heading } = track;
  const n = t.length;
  const i = bracketIndex(t, time, cursor);
  if (cursor && i >= 0) cursor.index = i;
  if (i < 0 || (i === n - 1 && time > t[n - 1])) {
    out.present = false;
    return out;
  }
  out.present = true;
  if (i === n - 1) {
    out.x = x[i];
    out.y = y[i];
    out.heading = heading[i];
    out.speed = 0;
    out.stale = false;
    return out;
  }
  const dt = t[i + 1] - t[i];
  const f = (time - t[i]) / dt;
  out.x = x[i] + (x[i + 1] - x[i]) * f;
  out.y = y[i] + (y[i + 1] - y[i]) * f;
  out.heading = lerpAngleDeg(heading[i], heading[i + 1], f);
  out.speed = Math.hypot(x[i + 1] - x[i], y[i + 1] - y[i]) / (dt / 1000);
  out.stale = dt > maxGapMs;
  return out;
}

/**
 * Headings derived from the direction of travel: at each sample the bearing from the previous sample to the next
 * (a central difference, which smooths a little). Where the actor stands still, the last heading is kept, and the
 * first known heading is copied back to the start.
 */
export function headingsFromTravel(x: Float64Array, y: Float64Array): Float64Array {
  const n = x.length;
  const out = new Float64Array(n).fill(Number.NaN);
  for (let i = 0; i < n; i++) {
    const a = Math.max(0, i - 1);
    const b = Math.min(n - 1, i + 1);
    if (Math.hypot(x[b] - x[a], y[b] - y[a]) >= MIN_MOVE_M) out[i] = bearingDeg({ x: x[a], y: y[a] }, { x: x[b], y: y[b] });
    else if (i > 0) out[i] = out[i - 1];
  }
  const first = out.findIndex((h) => Number.isFinite(h));
  if (first < 0) return out.fill(0);
  out.fill(out[first], 0, first);
  return out;
}

/** Median time between samples in ms; 0 for fewer than two samples. */
export function medianIntervalMs(t: Float64Array): number {
  if (t.length < 2) return 0;
  const diffs = new Float64Array(t.length - 1);
  for (let i = 1; i < t.length; i++) diffs[i - 1] = t[i] - t[i - 1];
  diffs.sort();
  return diffs[diffs.length >> 1];
}

/**
 * The track resampled at a fixed rate, from the first sample on. Not needed for playback, which interpolates
 * anyway; useful to thin a dense track before analysis or to align several tracks on one time grid.
 */
export function resampleTrack(track: Track, hz: number): Track {
  if (track.t.length < 2 || Number.isNaN(hz) || hz <= 0) return track;
  const step = 1000 / hz;
  const start = track.t[0];
  const count = Math.floor((track.t[track.t.length - 1] - start) / step) + 1;
  const t = new Float64Array(count);
  const x = new Float64Array(count);
  const y = new Float64Array(count);
  const heading = new Float64Array(count);
  const sample = emptySample();
  const cursor: TrackCursor = { index: 0 };
  for (let k = 0; k < count; k++) {
    t[k] = start + k * step;
    sampleTrack(track, t[k], sample, Number.POSITIVE_INFINITY, cursor);
    x[k] = sample.x;
    y[k] = sample.y;
    heading[k] = sample.heading;
  }
  return { t, x, y, heading };
}
