import { bearingDeg, distance, separation } from './geometry';
import { Point2, ReplayScene } from './scene.types';
import { sampleTrack, emptySample } from './track';

/** What two actors' positions and speeds say at one moment. */
export interface CompareReadout {
  /** Metres between the two actors. */
  readonly distance: number;
  /** Degrees clockwise from north, from the first actor towards the second; NaN when they coincide. */
  readonly bearing: number;
  /** Metres per second over ground, for each actor. */
  readonly speedA: number;
  readonly speedB: number;
  /** Metres the second actor is ahead of the first along the reference axis, and to its right across it; when an axis is given. */
  readonly along?: number;
  readonly across?: number;
}

/**
 * The comparison of two actors at `time`, or undefined when either is not on the scene then. `axisDeg` is the bearing
 * the reference points to: with a wind series it is where the wind comes from, so a positive `along` means the second
 * actor is further upwind.
 */
export function compareAt(scene: ReplayScene, idA: string, idB: string, time: number, axisDeg?: number): CompareReadout | undefined {
  const a = scene.actors.find((actor) => actor.id === idA);
  const b = scene.actors.find((actor) => actor.id === idB);
  if (!a || !b || a.id === b.id) return undefined;
  const sa = sampleTrack(a.track, time, emptySample(), Number.POSITIVE_INFINITY);
  const sb = sampleTrack(b.track, time, emptySample(), Number.POSITIVE_INFINITY);
  if (!sa.present || !sb.present) return undefined;
  const pa: Point2 = { x: sa.x, y: sa.y };
  const pb: Point2 = { x: sb.x, y: sb.y };
  const readout: CompareReadout = {
    distance: distance(pa, pb),
    bearing: bearingDeg(pa, pb),
    speedA: sa.speed,
    speedB: sb.speed,
  };
  if (axisDeg === undefined || !Number.isFinite(axisDeg)) return readout;
  const along = separation(pa, pb, axisDeg);
  return { ...readout, along: along.along, across: along.across };
}
