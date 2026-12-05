import { describe, expect, it } from 'vitest';
import { ACTOR_PALETTE, buildScene, toEpoch } from './build-scene';
import { generateSyntheticScene } from './synthetic-scene';

describe('toEpoch', () => {
  it('reads numbers, numeric text and ISO text', () => {
    expect(toEpoch(5)).toBe(5);
    expect(toEpoch('7')).toBe(7);
    expect(toEpoch('2026-06-01T10:00:00Z')).toBe(Date.UTC(2026, 5, 1, 10));
    expect(toEpoch('nonsense')).toBeNaN();
    expect(toEpoch(undefined)).toBeNaN();
    expect(toEpoch(Number.POSITIVE_INFINITY)).toBeNaN();
  });
});

describe('buildScene', () => {
  it('projects a geo scene around the centroid and sorts and dedupes samples', () => {
    const scene = buildScene({
      actors: [
        {
          id: 'a',
          points: [
            { t: 2000, lat: 47.001, lon: 19 },
            { t: '1970-01-01T00:00:01Z', lat: 47, lon: 19 },
            { t: 2000, lat: 47.002, lon: 19 },
            { t: 'bad', lat: 47, lon: 19 },
          ],
        },
      ],
    });
    expect(scene.frame.kind).toBe('geo');
    expect(scene.origin?.lat).toBeCloseTo(47.001);
    const track = scene.actors[0].track;
    expect(Array.from(track.t)).toEqual([1000, 2000]);
    expect(track.y[1]).toBeGreaterThan(track.y[0]);
    expect(scene.actors[0].color).toBe(ACTOR_PALETTE[0]);
    expect(scene.actors[0].glyph).toBe('arrow');
    expect(scene.issues.map((i) => i.code)).toEqual(['bad-position']);
    expect(scene.start).toBe(1000);
    expect(scene.end).toBe(2000);
    expect(scene.timeZero).toBe(1000);
  });

  it('reads planar and columnar tracks and keeps the given range and time zero', () => {
    const scene = buildScene({
      frame: { kind: 'planar' },
      timeRange: { start: 0, end: 10_000 },
      timeZero: 3000,
      actors: [{ id: 'p', label: 'P', color: 'red', glyph: 'dot', points: { t: [0, 1000], x: [0, 5], y: [0, 0], hdg: [90, Number.NaN] } }],
    });
    expect(scene.frame.kind).toBe('planar');
    expect(scene.origin).toBeUndefined();
    expect(Array.from(scene.actors[0].track.x)).toEqual([0, 5]);
    expect(scene.actors[0].track.heading[0]).toBe(90);
    expect(scene.actors[0].track.heading[1]).toBeCloseTo(90);
    expect(scene.end).toBe(10_000);
    expect(scene.timeZero).toBe(3000);
    expect(scene.bounds).toEqual({ minX: 0, minY: 0, maxX: 5, maxY: 0 });
  });

  it('detects a planar frame from x/y data', () => {
    expect(buildScene({ actors: [{ id: 'p', points: [{ t: 0, x: 1, y: 2 }] }] }).frame.kind).toBe('planar');
  });

  it('reads features in every position shape, series and events', () => {
    const scene = buildScene({
      frame: { kind: 'geo', origin: { lat: 47, lon: 19 } },
      actors: [{ id: 'a', points: [{ t: 0, lat: 47, lon: 19 }] }],
      features: [
        { id: 'm', kind: 'point', points: [{ latitude: 47, longitude: 19 }], validFrom: '1970-01-01T00:00:05Z' },
        { id: 'l', kind: 'line', points: [{ lat: 47, lon: 19 }, { lat: 47.001, lon: 19 }], color: 'blue' },
        { id: 'bad', kind: 'point', points: [{ foo: 1 } as never] },
      ],
      series: [{ id: 'w', convention: 'from', samples: [{ t: 10, direction: 200, magnitude: 5 }, { t: 0, direction: 190 }] }, { id: 'empty', samples: [] }],
      events: [{ id: 'e2', t: 20 }, { id: 'e1', t: 10, kind: 'k', actorIds: ['a'], severity: 'error' }, { id: 'no-time', t: 'x' }],
    });
    expect(scene.features.map((f) => f.id)).toEqual(['m', 'l']);
    expect(scene.features[0].points[0].x).toBeCloseTo(0);
    expect(scene.features[0].validFrom).toBe(5000);
    expect(scene.features[1].color).toBe('blue');
    expect(Array.from(scene.series[0].direction)).toEqual([190, 200]);
    expect(scene.series[0].magnitude[0]).toBeNaN();
    expect(scene.events.map((e) => e.id)).toEqual(['e1', 'e2']);
    expect(scene.events[0]).toMatchObject({ kind: 'k', label: 'k', severity: 'error', actorIds: ['a'] });
    expect(scene.events[1]).toMatchObject({ kind: 'event', severity: 'info' });
    expect(scene.issues.map((i) => i.code).sort()).toEqual(['bad-direction', 'bad-position', 'bad-time']);
  });

  it('keeps the first of duplicate ids and reports an empty scene', () => {
    const dup = buildScene({ actors: [{ id: 'a', points: [{ t: 0, x: 0, y: 0 }] }, { id: 'a', points: [{ t: 0, x: 1, y: 1 }] }] });
    expect(dup.actors).toHaveLength(1);
    expect(dup.issues[0].code).toBe('duplicate-id');
    const empty = buildScene({ actors: [{ id: 'x', points: [] }] });
    expect(empty.issues.map((i) => i.code)).toEqual(['no-points', 'empty-scene']);
    expect(empty.start).toBe(0);
    expect(empty.bounds.maxX).toBe(50);
  });

  it('builds the synthetic scene without issues', () => {
    const scene = buildScene(generateSyntheticScene({ actorCount: 3, durationSeconds: 120 }));
    expect(scene.issues).toEqual([]);
    expect(scene.actors).toHaveLength(3);
    expect(scene.features.map((f) => f.kind)).toContain('polygon');
    expect(scene.series[0].convention).toBe('from');
    expect(scene.end - scene.start).toBe(120_000);
    expect(scene.actors[0].medianIntervalMs).toBe(1000);
  });
});
