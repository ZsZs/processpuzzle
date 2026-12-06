/**
 * The replay's data model, in two forms.
 *
 * - `*Input` is what loaders produce: JSON-friendly, positions in degrees or metres, times as epoch ms or ISO text,
 *   in any order. It is the shape a base-entity attribute can hold, and the one a business starter's loader writes.
 * - The built form (`ReplayScene`) is what `buildScene` makes of it: every position projected into one metre frame,
 *   samples sorted, tracks in typed arrays. The renderer reads only this form.
 *
 * Nothing here knows what moves. An actor is a boat, a truck or a person; a series is wind, current or a heading
 * reference; an event is whatever the analysis that produced it says it is.
 */

/** Epoch milliseconds, or an ISO-8601 date-time. */
export type TimeInput = number | string;

export interface LatLon {
  lat: number;
  lon: number;
}

export interface Point2 {
  x: number;
  y: number;
}

/** A position: degrees (`lat`/`lon`, or base-entity's `GEO_LOCATION` shape `latitude`/`longitude`) or metres (`x`/`y`). */
export type PositionInput = LatLon | { latitude: number; longitude: number } | Point2;

/** One sample of a track: the track-recording wire format (`lat`/`lon`) or planar metres (`x`/`y`). `hdg` is in degrees. */
export interface TrackPointInput {
  t: TimeInput;
  lat?: number;
  lon?: number;
  x?: number;
  y?: number;
  hdg?: number;
}

/** A track as parallel arrays, for large tracks: about half the size of the point form in JSON. */
export interface ColumnarTrackInput {
  t: TimeInput[];
  lat?: number[];
  lon?: number[];
  x?: number[];
  y?: number[];
  hdg?: number[];
}

export type ReplayFrameInput = { kind: 'geo'; origin?: LatLon } | { kind: 'planar' };

export interface ActorInput {
  id: string;
  label?: string;
  color?: string;
  /** The name of a registered glyph; `arrow` when absent. */
  glyph?: string;
  points: TrackPointInput[] | ColumnarTrackInput;
}

export type FeatureKind = 'point' | 'line' | 'polygon';

export interface FeatureInput {
  id: string;
  kind: FeatureKind;
  points: PositionInput[];
  label?: string;
  color?: string;
  /** Shown only from this time on, e.g. a mark laid after the start. */
  validFrom?: TimeInput;
  validTo?: TimeInput;
}

/** Whether a direction tells where the quantity comes from (wind) or where it goes to (current). */
export type DirectionConvention = 'from' | 'to';

export interface SeriesSampleInput {
  t: TimeInput;
  /** Degrees clockwise from north (planar: from +y). */
  direction: number;
  magnitude?: number;
}

export interface SeriesInput {
  id: string;
  label?: string;
  convention?: DirectionConvention;
  samples: SeriesSampleInput[];
}

export type EventSeverity = 'info' | 'warning' | 'error';

export interface EventInput {
  id: string;
  t: TimeInput;
  endT?: TimeInput;
  kind?: string;
  label?: string;
  actorIds?: string[];
  severity?: EventSeverity;
}

export interface ReplaySceneInput {
  frame?: ReplayFrameInput;
  /** Derived from the tracks when absent. */
  timeRange?: { start: TimeInput; end: TimeInput };
  /** The moment shown as 00:00, e.g. a race start; the start of the range when absent. */
  timeZero?: TimeInput;
  actors?: ActorInput[];
  features?: FeatureInput[];
  series?: SeriesInput[];
  events?: EventInput[];
}

// --- built form ---

/** Parallel arrays, sorted by `t`. `heading` is always filled: from the data, or else from the direction of travel. */
export interface Track {
  readonly t: Float64Array;
  readonly x: Float64Array;
  readonly y: Float64Array;
  /** Degrees clockwise from north. */
  readonly heading: Float64Array;
}

export interface ReplayActor {
  readonly id: string;
  readonly label: string;
  readonly color: string;
  readonly glyph: string;
  readonly track: Track;
  /** Median time between samples, in ms: the basis of the data-quality hint. */
  readonly medianIntervalMs: number;
}

export interface ReplayFeature {
  readonly id: string;
  readonly kind: FeatureKind;
  readonly points: readonly Point2[];
  readonly label?: string;
  readonly color: string;
  readonly validFrom?: number;
  readonly validTo?: number;
}

export interface ReplaySeries {
  readonly id: string;
  readonly label: string;
  readonly convention: DirectionConvention;
  readonly t: Float64Array;
  readonly direction: Float64Array;
  /** NaN where a sample has no magnitude. */
  readonly magnitude: Float64Array;
}

export interface ReplayEvent {
  readonly id: string;
  readonly t: number;
  readonly endT?: number;
  readonly kind: string;
  readonly label: string;
  readonly actorIds: readonly string[];
  readonly severity: EventSeverity;
}

export interface Bounds {
  readonly minX: number;
  readonly minY: number;
  readonly maxX: number;
  readonly maxY: number;
}

/** A problem `buildScene` worked around rather than failing on, so one bad track does not blank the replay. */
export interface SceneIssue {
  readonly code: 'no-points' | 'bad-time' | 'bad-position' | 'empty-scene' | 'duplicate-id' | 'bad-direction';
  readonly subject?: string;
  readonly message: string;
}

export interface ReplayScene {
  readonly frame: ReplayFrameInput & { kind: 'geo' | 'planar' };
  /** Set for a geo frame: the origin the metre frame is centered on. */
  readonly origin?: LatLon;
  readonly start: number;
  readonly end: number;
  readonly timeZero: number;
  readonly actors: readonly ReplayActor[];
  readonly features: readonly ReplayFeature[];
  readonly series: readonly ReplaySeries[];
  readonly events: readonly ReplayEvent[];
  /** Of every track point and feature, in metres. */
  readonly bounds: Bounds;
  readonly issues: readonly SceneIssue[];
}
