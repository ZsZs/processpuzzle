import { describe, expect, it } from 'vitest';
import { buildScene } from './build-scene';
import { CompareReadout, compareAt } from './compare';

const scene = buildScene({
  frame: { kind: 'planar' },
  actors: [
    {
      id: 'a',
      points: [
        { t: 0, x: 0, y: 0 },
        { t: 10_000, x: 0, y: 30 },
      ],
    },
    {
      id: 'b',
      points: [
        { t: 0, x: 30, y: 0 },
        { t: 10_000, x: 30, y: 40 },
      ],
    },
    { id: 'late', points: [{ t: 5000, x: 1, y: 1 }] },
  ],
});

describe('compareAt', () => {
  it('gives the distance, bearing and speeds of two actors at a time', () => {
    const r = compareAt(scene, 'a', 'b', 0) as CompareReadout;
    expect(r.distance).toBeCloseTo(30);
    expect(r.bearing).toBeCloseTo(90);
    expect(r.speedA).toBeCloseTo(3);
    expect(r.along).toBeUndefined();
  });

  it('interpolates both actors to the time asked for', () => {
    const r = compareAt(scene, 'a', 'b', 5000) as CompareReadout;
    // At 5 s A is at (0, 15) and B at (30, 20).
    expect(r.distance).toBeCloseTo(Math.hypot(30, 5));
  });

  it('splits the separation along and across a reference axis', () => {
    // Axis 0 (north): B is 5 m north of A and 30 m east of it, so 30 m to its right.
    const r = compareAt(scene, 'a', 'b', 5000, 0) as CompareReadout;
    expect(r.along).toBeCloseTo(5);
    expect(r.across).toBeCloseTo(30);
  });

  it('is undefined when an actor is absent, the same as the other, or unknown', () => {
    expect(compareAt(scene, 'a', 'late', 0)).toBeUndefined();
    expect(compareAt(scene, 'a', 'a', 0)).toBeUndefined();
    expect(compareAt(scene, 'a', 'nope', 0)).toBeUndefined();
  });

  it('gives no bearing for actors at the same place, rather than a wrong one', () => {
    const together = buildScene({
      frame: { kind: 'planar' },
      actors: [
        { id: 'p', points: [{ t: 0, x: 5, y: 5 }] },
        { id: 'q', points: [{ t: 0, x: 5, y: 5 }] },
      ],
    });
    const r = compareAt(together, 'p', 'q', 0) as CompareReadout;
    expect(r.distance).toBe(0);
    expect(Number.isNaN(r.bearing)).toBe(true);
  });
});
