import { describe, expect, it } from 'vitest';
import { syntheticReplayProps } from './replay-sample';

describe('syntheticReplayProps', () => {
  const props = syntheticReplayProps();

  it('places the synthetic fleet on a geo frame, with the orientation of its reference direction', () => {
    expect(props).toMatchObject({ frame: 'geo', orientation: 'series', orientationSeries: 'reference' });
  });

  it('brings eight actors, their course features and their events', () => {
    expect(props['actors']).toHaveLength(8);
    expect((props['features'] as unknown[]).length).toBeGreaterThan(0);
    expect((props['events'] as unknown[]).length).toBeGreaterThan(0);
  });

  it('flattens the reference direction into one object per sample, the shape the series mapping reads', () => {
    const samples = props['series'] as Array<{ t: number; direction: number; magnitude: number }>;
    expect(samples.length).toBeGreaterThan(1);
    expect(samples[0]).toEqual(expect.objectContaining({ t: expect.any(Number), direction: expect.any(Number), magnitude: expect.any(Number) }));
  });
});
