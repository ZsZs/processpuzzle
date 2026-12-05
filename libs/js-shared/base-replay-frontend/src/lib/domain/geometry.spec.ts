import { describe, expect, it } from 'vitest';
import { bearingDeg, circularMeanDeg, distance, lerpAngleDeg, normalizeDeg, separation } from './geometry';
import { LocalMercator } from './local-mercator';

describe('geometry', () => {
  it('normalizes angles into [0, 360)', () => {
    expect(normalizeDeg(-90)).toBe(270);
    expect(normalizeDeg(720)).toBe(0);
    expect(normalizeDeg(45)).toBe(45);
  });

  it('measures bearings clockwise from north', () => {
    const o = { x: 0, y: 0 };
    expect(bearingDeg(o, { x: 0, y: 1 })).toBeCloseTo(0);
    expect(bearingDeg(o, { x: 1, y: 0 })).toBeCloseTo(90);
    expect(bearingDeg(o, { x: 0, y: -1 })).toBeCloseTo(180);
    expect(bearingDeg(o, { x: -1, y: 0 })).toBeCloseTo(270);
    expect(bearingDeg(o, o)).toBeNaN();
    expect(distance(o, { x: 3, y: 4 })).toBe(5);
  });

  it('blends angles along the shorter arc', () => {
    expect(lerpAngleDeg(350, 10, 0.5)).toBeCloseTo(0);
    expect(lerpAngleDeg(10, 350, 0.25)).toBeCloseTo(5);
    expect(lerpAngleDeg(90, 180, 0.5)).toBeCloseTo(135);
  });

  it('averages angles on the circle', () => {
    expect(normalizeDeg(circularMeanDeg([350, 10]) + 0.5)).toBeCloseTo(0.5);
    expect(circularMeanDeg([80, 100, Number.NaN])).toBeCloseTo(90);
    expect(circularMeanDeg([])).toBeNaN();
    expect(circularMeanDeg([0, 180])).toBeNaN();
  });

  it('splits a separation along and across an axis', () => {
    const north = separation({ x: 0, y: 0 }, { x: 3, y: 4 }, 0);
    expect(north.along).toBeCloseTo(4);
    expect(north.across).toBeCloseTo(3);
    const east = separation({ x: 0, y: 0 }, { x: 3, y: 4 }, 90);
    expect(east.along).toBeCloseTo(3);
    expect(east.across).toBeCloseTo(-4);
  });
});

describe('LocalMercator', () => {
  const projection = new LocalMercator({ lat: 46.95, lon: 17.89 });

  it('puts the origin at (0, 0) and round-trips', () => {
    const o = projection.project(46.95, 17.89);
    expect(o.x).toBeCloseTo(0, 6);
    expect(o.y).toBeCloseTo(0, 6);
    const back = projection.unproject(1234, -567);
    const again = projection.project(back.lat, back.lon);
    expect(again.x).toBeCloseTo(1234, 6);
    expect(again.y).toBeCloseTo(-567, 6);
  });

  it('measures metres near the origin to within 0.3 %', () => {
    // 0.01° of latitude is about 1112 m; 0.01° of longitude at 46.95° is about 760 m.
    expect(projection.project(46.96, 17.89).y).toBeCloseTo(1112, -1);
    expect(projection.project(46.95, 17.9).x).toBeCloseTo(760.0, -1);
    // 0.018° is about 2001.6 m of real meridian. The projection assumes a sphere of 6378137 m and widens with distance,
    // so it reads a little more: 0.1 % from the sphere, 0.03 % from the distance at 2 km.
    const far = projection.project(46.95 + 0.018, 17.89);
    expect(Math.abs(far.y - 2001.6) / 2001.6).toBeLessThan(0.003);
  });

  it('maps tile corners to local metres and back', () => {
    const z = 15;
    const { tx, ty } = projection.localToTile(0, 0, z);
    const corner = projection.tileToLocal(tx, ty, z);
    expect(corner.x).toBeCloseTo(0, 6);
    expect(corner.y).toBeCloseTo(0, 6);
    const next = projection.tileToLocal(tx + 1, ty, z);
    expect(next.x - corner.x).toBeCloseTo(projection.tileSize(z), 6);
    // Tile y grows to the south, local y to the north.
    expect(projection.tileToLocal(tx, ty + 1, z).y).toBeLessThan(corner.y);
  });
});
