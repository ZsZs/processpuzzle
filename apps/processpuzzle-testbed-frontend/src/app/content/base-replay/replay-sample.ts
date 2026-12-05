import { generateSyntheticScene } from '@processpuzzle/base-replay';

/**
 * The props of a `track-replay` placement with a generic synthetic fleet: eight actors lapping four waypoints, a
 * reference direction, a gate, an area and events. It is the same data a designer would bind; nothing here is sailing.
 */
export function syntheticReplayProps(): Record<string, unknown> {
  const scene = generateSyntheticScene({ actorCount: 8, durationSeconds: 900 });
  return {
    frame: 'geo',
    actors: scene.actors,
    features: scene.features,
    // The series mapping reads one object per sample, so the samples of the reference direction are flattened.
    series: (scene.series ?? []).flatMap((series) => series.samples),
    events: scene.events,
    orientation: 'series',
    orientationSeries: 'reference',
    trailSeconds: 90,
    initialSpeed: 15,
    height: '560px',
  };
}
