import { describe, expect, it } from 'vitest';
import { Track } from './scene.types';
import { bracketIndex, emptySample, headingsFromTravel, medianIntervalMs, resampleTrack, sampleTrack, TrackCursor } from './track';

function track(points: [number, number, number][], heading?: number[]): Track {
  const x = Float64Array.from(points, (p) => p[1]);
  const y = Float64Array.from(points, (p) => p[2]);
  return { t: Float64Array.from(points, (p) => p[0]), x, y, heading: heading ? Float64Array.from(heading) : headingsFromTravel(x, y) };
}

const LINE = track([
  [0, 0, 0],
  [1000, 0, 10],
  [2000, 10, 10],
  [60_000, 10, 20],
]);

describe('bracketIndex', () => {
  const t = LINE.t;

  it('finds the bracket by search and by cursor hint', () => {
    expect(bracketIndex(t, -1)).toBe(-1);
    expect(bracketIndex(t, 0)).toBe(0);
    expect(bracketIndex(t, 1500)).toBe(1);
    expect(bracketIndex(t, 60_000)).toBe(3);
    expect(bracketIndex(t, 99_000)).toBe(3);
    const cursor: TrackCursor = { index: 0 };
    expect(bracketIndex(t, 1500, cursor)).toBe(1);
    expect(bracketIndex(t, 30_000, { index: 2 })).toBe(2);
    expect(bracketIndex(new Float64Array(0), 5)).toBe(-1);
  });
});

describe('sampleTrack', () => {
  it('interpolates position, heading and speed between samples', () => {
    const s = sampleTrack(LINE, 500, emptySample(), 10_000);
    expect(s.present).toBe(true);
    expect(s.x).toBeCloseTo(0);
    expect(s.y).toBeCloseTo(5);
    expect(s.speed).toBeCloseTo(10);
    expect(s.stale).toBe(false);
    const turn = sampleTrack(LINE, 1500, emptySample(), 10_000);
    expect(turn.x).toBeCloseTo(5);
    expect(turn.heading).toBeGreaterThan(0);
    expect(turn.heading).toBeLessThan(90);
  });

  it('is absent before the first and after the last sample, present at the last', () => {
    expect(sampleTrack(LINE, -1, emptySample(), 10_000).present).toBe(false);
    expect(sampleTrack(LINE, 60_001, emptySample(), 10_000).present).toBe(false);
    const last = sampleTrack(LINE, 60_000, emptySample(), 10_000);
    expect(last.present).toBe(true);
    expect(last.y).toBe(20);
    expect(last.speed).toBe(0);
  });

  it('marks a position inside a long gap as stale', () => {
    expect(sampleTrack(LINE, 30_000, emptySample(), 10_000).stale).toBe(true);
  });

  it('updates the cursor', () => {
    const cursor = { index: 0 };
    sampleTrack(LINE, 2500, emptySample(), 10_000, cursor);
    expect(cursor.index).toBe(2);
  });

  it('uses the headings of the data when given', () => {
    const given = track(
      [
        [0, 0, 0],
        [1000, 0, 10],
      ],
      [350, 10],
    );
    expect(sampleTrack(given, 500, emptySample(), 10_000).heading).toBeCloseTo(0);
  });
});

describe('headingsFromTravel', () => {
  it('derives headings and keeps the last one while standing still', () => {
    const h = headingsFromTravel(Float64Array.from([0, 0, 0, 10]), Float64Array.from([0, 10, 10, 10]));
    expect(h[0]).toBeCloseTo(0);
    expect(h[1]).toBeCloseTo(0);
    expect(h[2]).toBeCloseTo(90);
    expect(h[3]).toBeCloseTo(90);
  });

  it('copies the first known heading back over a still start, and is 0 for a still track', () => {
    const h = headingsFromTravel(Float64Array.from([0, 0, 0, 0, 10]), Float64Array.from([0, 0, 0, 0, 0]));
    expect(h[0]).toBeCloseTo(90);
    expect(Array.from(headingsFromTravel(Float64Array.from([1, 1]), Float64Array.from([1, 1])))).toEqual([0, 0]);
  });
});

describe('medianIntervalMs and resampleTrack', () => {
  it('takes the median sampling interval', () => {
    expect(medianIntervalMs(LINE.t)).toBe(1000);
    expect(medianIntervalMs(Float64Array.from([5]))).toBe(0);
  });

  it('resamples at a fixed rate', () => {
    const r = resampleTrack(LINE, 0.5);
    expect(r.t).toHaveLength(31);
    expect(r.t[1]).toBe(2000);
    expect(r.x[1]).toBeCloseTo(10);
    expect(resampleTrack(LINE, 0)).toBe(LINE);
  });
});
