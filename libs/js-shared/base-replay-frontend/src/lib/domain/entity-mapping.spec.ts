import { describe, expect, it } from 'vitest';
import { mapActors, mapEvents, mapFeatures, mapSeries, resolveQuery, valueAt } from './entity-mapping';

describe('entity mapping', () => {
  it('reads dotted paths', () => {
    expect(valueAt({ a: { b: 3 } }, 'a.b')).toBe(3);
    expect(valueAt({ a: null }, 'a.b')).toBeUndefined();
    expect(valueAt({ a: 1 }, undefined)).toBeUndefined();
  });

  it('substitutes the scope into a query, quoting when needed', () => {
    expect(resolveQuery('raceId=={scope}', 'r-1')).toBe('raceId==r-1');
    expect(resolveQuery('name=={scope}', 'a "b"')).toBe('name=="a \\"b\\""');
    expect(resolveQuery('raceId=={scope}', '')).toBeUndefined();
    expect(resolveQuery('active==true', undefined)).toBe('active==true');
    expect(resolveQuery(undefined, 'x')).toBeUndefined();
  });

  it('maps actors with defaults and custom paths', () => {
    const points = [{ t: 0, lat: 1, lon: 2 }];
    expect(mapActors([{ id: 'a', label: 'A', points }, { x: 1 }])).toEqual([
      { id: 'a', label: 'A', color: undefined, glyph: undefined, points },
      { id: 'actor-2', label: undefined, color: undefined, glyph: undefined, points: [] },
    ]);
    const custom = mapActors([{ boat: { sail: 'HUN 7' }, track: points, hull: 'boat' }], { id: 'boat.sail', label: 'boat.sail', points: 'track', glyph: 'hull' });
    expect(custom[0]).toMatchObject({ id: 'HUN 7', label: 'HUN 7', glyph: 'boat', points });
  });

  it('maps features and decides their kind', () => {
    const [mark, line, area] = mapFeatures(
      [
        { id: 'm', position: { lat: 1, lon: 2 } },
        { id: 'l', position: [{ x: 0, y: 0 }, { x: 1, y: 1 }], validFrom: 5 },
        { id: 'p', position: [{ x: 0, y: 0 }, { x: 1, y: 1 }], kind: 'polygon' },
      ],
      { points: 'position' },
    );
    expect(mark.kind).toBe('point');
    expect(mark.points).toHaveLength(1);
    expect(line.kind).toBe('line');
    expect(line.validFrom).toBe(5);
    expect(area.kind).toBe('polygon');
    expect(mapFeatures([{ points: [{ x: 1, y: 1 }] }], { fixedKind: 'polygon' })[0].kind).toBe('polygon');
  });

  it('groups series samples', () => {
    const series = mapSeries(
      [
        { t: 1, direction: 200, magnitude: 5, source: 'a' },
        { t: 2, direction: 210, source: 'a' },
        { t: 1, direction: 90, source: 'b' },
      ],
      { group: 'source', convention: 'from' },
    );
    expect(series.map((s) => [s.id, s.samples.length, s.convention])).toEqual([['a', 2, 'from'], ['b', 1, 'from']]);
    expect(series[0].samples[1].magnitude).toBeUndefined();
    const single = mapSeries([{ t: 1, direction: 1 }], { label: 'Wind' });
    expect(single[0]).toMatchObject({ id: 'series', label: 'Wind', convention: 'to' });
  });

  it('maps events with severities and actor ids', () => {
    const events = mapEvents([
      { id: 'e1', t: 5, kind: 'k', severity: 'ERROR', actorIds: ['a', 2] },
      { t: 6, severity: 'weird', actorIds: 'solo' },
      { t: 7 },
    ]);
    expect(events[0]).toMatchObject({ id: 'e1', severity: 'error', actorIds: ['a', '2'] });
    expect(events[1]).toMatchObject({ id: 'event-2', severity: 'info', actorIds: ['solo'] });
    expect(events[2].actorIds).toEqual([]);
  });
});
