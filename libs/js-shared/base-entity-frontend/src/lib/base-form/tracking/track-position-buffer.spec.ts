import { describe, expect, it } from 'vitest';
import { TrackFix, TrackPositionBuffer } from './track-position-buffer';

const fix = (n: number): TrackFix => ({ capturedAt: new Date(n * 1000).toISOString(), latitude: 47.5, longitude: 19.04 + n / 1e5 });

describe('TrackPositionBuffer', () => {
  it('takes the oldest batch and puts a batch that failed back in front, in order', () => {
    const buffer = new TrackPositionBuffer(2, 10);
    [1, 2, 3].forEach((n) => buffer.push(fix(n)));

    const first = buffer.take();
    buffer.requeue(first);

    expect(first).toEqual([fix(1), fix(2)]);
    expect(buffer.take()).toEqual([fix(1), fix(2)]);
    expect(buffer.size).toBe(1);
  });

  it('drops the oldest fixes beyond its bound instead of growing without limit', () => {
    const buffer = new TrackPositionBuffer(50, 3);
    [1, 2, 3, 4, 5].forEach((n) => buffer.push(fix(n)));

    expect(buffer.size).toBe(3);
    expect(buffer.take()).toEqual([fix(3), fix(4), fix(5)]);
  });
});
