import { LocalMercator } from './local-mercator';
import { headingsFromTravel, medianIntervalMs } from './track';
import {
  ActorInput,
  Bounds,
  ColumnarTrackInput,
  EventInput,
  FeatureInput,
  LatLon,
  Point2,
  PositionInput,
  ReplayActor,
  ReplayEvent,
  ReplayFeature,
  ReplayScene,
  ReplaySceneInput,
  ReplaySeries,
  SceneIssue,
  SeriesInput,
  TimeInput,
  TrackPointInput,
} from './scene.types';

/** Colors given, in turn, to actors that bring none: distinguishable on a light background and on map tiles. */
export const ACTOR_PALETTE = ['#e6194b', '#3cb44b', '#4363d8', '#f58231', '#911eb4', '#42d4f4', '#f032e6', '#9a6324', '#469990', '#800000', '#808000', '#000075'];
export const DEFAULT_FEATURE_COLOR = '#37474f';
export const DEFAULT_GLYPH = 'arrow';

/** Epoch ms of a time input, or NaN. */
export function toEpoch(value: TimeInput | undefined | null): number {
  if (typeof value === 'number') return Number.isFinite(value) ? value : Number.NaN;
  if (typeof value === 'string' && value.trim() !== '') {
    const asNumber = Number(value);
    return Number.isFinite(asNumber) ? asNumber : Date.parse(value);
  }
  return Number.NaN;
}

interface RawSample {
  t: number;
  /** lat or x */
  a: number;
  /** lon or y */
  b: number;
  hdg: number;
}

type Projector = (a: number, b: number) => Point2;

/** Reads `{lat, lon}`, `{latitude, longitude}` or `{x, y}` as degrees or metres; undefined for anything else. */
function readPosition(position: PositionInput | null | undefined, geo: boolean): { a: number; b: number } | undefined {
  if (!position || typeof position !== 'object') return undefined;
  const p = position as Record<string, unknown>;
  const pick = (...keys: string[]) => keys.map((key) => p[key]).find((v) => typeof v === 'number' && Number.isFinite(v)) as number | undefined;
  const a = geo ? pick('lat', 'latitude') : pick('x');
  const b = geo ? pick('lon', 'longitude') : pick('y');
  return a === undefined || b === undefined ? undefined : { a, b };
}

function isColumnar(points: ActorInput['points']): points is ColumnarTrackInput {
  return !Array.isArray(points) && !!points && Array.isArray((points as ColumnarTrackInput).t);
}

function rawSamples(points: ActorInput['points'], geo: boolean): RawSample[] {
  if (isColumnar(points)) {
    const as = geo ? points.lat : points.x;
    const bs = geo ? points.lon : points.y;
    return points.t.map((t, i) => ({ t: toEpoch(t), a: as?.[i] ?? Number.NaN, b: bs?.[i] ?? Number.NaN, hdg: points.hdg?.[i] ?? Number.NaN }));
  }
  if (!Array.isArray(points)) return [];
  return points.map((point: TrackPointInput) => {
    const position = readPosition(point as PositionInput, geo);
    return { t: toEpoch(point?.t), a: position?.a ?? Number.NaN, b: position?.b ?? Number.NaN, hdg: typeof point?.hdg === 'number' ? point.hdg : Number.NaN };
  });
}

/** Valid samples sorted by time; of two samples at the same time the later one in the input wins. */
function cleanSamples(samples: RawSample[]): { kept: RawSample[]; dropped: number } {
  const valid = samples.filter((s) => Number.isFinite(s.t) && Number.isFinite(s.a) && Number.isFinite(s.b));
  const sorted = valid.map((s, order) => ({ s, order })).sort((p, q) => p.s.t - q.s.t || p.order - q.order);
  const kept: RawSample[] = [];
  for (const { s } of sorted) {
    if (kept.length && kept[kept.length - 1].t === s.t) kept[kept.length - 1] = s;
    else kept.push(s);
  }
  return { kept, dropped: samples.length - valid.length };
}

function buildActor(input: ActorInput, index: number, geo: boolean, project: Projector, issues: SceneIssue[]): ReplayActor | undefined {
  const { kept, dropped } = cleanSamples(rawSamples(input.points, geo));
  if (dropped > 0) issues.push({ code: 'bad-position', subject: input.id, message: `${dropped} sample(s) without a valid time or position were left out.` });
  if (kept.length === 0) {
    issues.push({ code: 'no-points', subject: input.id, message: 'The actor has no usable samples.' });
    return undefined;
  }
  const n = kept.length;
  const t = new Float64Array(n);
  const x = new Float64Array(n);
  const y = new Float64Array(n);
  kept.forEach((s, i) => {
    const p = project(s.a, s.b);
    t[i] = s.t;
    x[i] = p.x;
    y[i] = p.y;
  });
  const derived = headingsFromTravel(x, y);
  const heading = derived.map((h, i) => (Number.isFinite(kept[i].hdg) ? kept[i].hdg : h));
  return {
    id: String(input.id),
    label: input.label ?? String(input.id),
    color: input.color || ACTOR_PALETTE[index % ACTOR_PALETTE.length],
    glyph: input.glyph || DEFAULT_GLYPH,
    track: { t, x, y, heading },
    medianIntervalMs: medianIntervalMs(t),
  };
}

function buildFeature(input: FeatureInput, geo: boolean, project: Projector, issues: SceneIssue[]): ReplayFeature | undefined {
  const positions = (Array.isArray(input.points) ? input.points : [input.points]).map((p) => readPosition(p, geo));
  const points = positions.filter((p): p is { a: number; b: number } => !!p).map((p) => project(p.a, p.b));
  if (points.length === 0) {
    issues.push({ code: 'bad-position', subject: input.id, message: 'The feature has no valid position.' });
    return undefined;
  }
  const validFrom = toEpoch(input.validFrom);
  const validTo = toEpoch(input.validTo);
  return {
    id: String(input.id),
    kind: input.kind ?? (points.length === 1 ? 'point' : 'line'),
    points,
    label: input.label,
    color: input.color || DEFAULT_FEATURE_COLOR,
    validFrom: Number.isFinite(validFrom) ? validFrom : undefined,
    validTo: Number.isFinite(validTo) ? validTo : undefined,
  };
}

function buildSeries(input: SeriesInput, issues: SceneIssue[]): ReplaySeries | undefined {
  const samples = (input.samples ?? [])
    .map((s) => ({ t: toEpoch(s.t), direction: Number(s.direction), magnitude: s.magnitude === undefined || s.magnitude === null ? Number.NaN : Number(s.magnitude) }))
    .filter((s) => Number.isFinite(s.t) && Number.isFinite(s.direction))
    .sort((p, q) => p.t - q.t);
  if (samples.length === 0) {
    issues.push({ code: 'bad-direction', subject: input.id, message: 'The series has no sample with a valid time and direction.' });
    return undefined;
  }
  return {
    id: String(input.id),
    label: input.label ?? String(input.id),
    convention: input.convention ?? 'to',
    t: Float64Array.from(samples, (s) => s.t),
    direction: Float64Array.from(samples, (s) => s.direction),
    magnitude: Float64Array.from(samples, (s) => s.magnitude),
  };
}

function buildEvent(input: EventInput, issues: SceneIssue[]): ReplayEvent | undefined {
  const t = toEpoch(input.t);
  if (!Number.isFinite(t)) {
    issues.push({ code: 'bad-time', subject: input.id, message: 'The event has no valid time.' });
    return undefined;
  }
  const endT = toEpoch(input.endT);
  return {
    id: String(input.id),
    t,
    endT: Number.isFinite(endT) ? endT : undefined,
    kind: input.kind ?? 'event',
    label: input.label ?? input.kind ?? String(input.id),
    actorIds: (input.actorIds ?? []).map(String),
    severity: input.severity ?? 'info',
  };
}

/** The center of the lat/lon bounding box of every actor sample and feature, as the default origin of a geo scene. */
function centroid(input: ReplaySceneInput): LatLon {
  let minLat = Infinity;
  let maxLat = -Infinity;
  let minLon = Infinity;
  let maxLon = -Infinity;
  const add = (a: number, b: number) => {
    if (!Number.isFinite(a) || !Number.isFinite(b)) return;
    minLat = Math.min(minLat, a);
    maxLat = Math.max(maxLat, a);
    minLon = Math.min(minLon, b);
    maxLon = Math.max(maxLon, b);
  };
  for (const actor of input.actors ?? []) for (const s of rawSamples(actor.points, true)) add(s.a, s.b);
  for (const feature of input.features ?? []) for (const p of feature.points ?? []) add(readPosition(p, true)?.a ?? Number.NaN, readPosition(p, true)?.b ?? Number.NaN);
  return Number.isFinite(minLat) ? { lat: (minLat + maxLat) / 2, lon: (minLon + maxLon) / 2 } : { lat: 0, lon: 0 };
}

function boundsOf(actors: readonly ReplayActor[], features: readonly ReplayFeature[]): Bounds {
  let minX = Infinity;
  let minY = Infinity;
  let maxX = -Infinity;
  let maxY = -Infinity;
  const add = (x: number, y: number) => {
    minX = Math.min(minX, x);
    minY = Math.min(minY, y);
    maxX = Math.max(maxX, x);
    maxY = Math.max(maxY, y);
  };
  for (const actor of actors) for (let i = 0; i < actor.track.t.length; i++) add(actor.track.x[i], actor.track.y[i]);
  for (const feature of features) for (const p of feature.points) add(p.x, p.y);
  return Number.isFinite(minX) ? { minX, minY, maxX, maxY } : { minX: -50, minY: -50, maxX: 50, maxY: 50 };
}

function timeRangeOf(input: ReplaySceneInput, actors: readonly ReplayActor[], events: readonly ReplayEvent[]): { start: number; end: number } {
  const start = toEpoch(input.timeRange?.start);
  const end = toEpoch(input.timeRange?.end);
  if (Number.isFinite(start) && Number.isFinite(end) && end >= start) return { start, end };
  const times = [...actors.flatMap((a) => [a.track.t[0], a.track.t[a.track.t.length - 1]]), ...events.map((e) => e.t)];
  if (times.length === 0) return { start: 0, end: 0 };
  return { start: Math.min(...times), end: Math.max(...times) };
}

/** Keeps the first of several items with the same id, and records an issue for the others. */
function uniqueById<T extends { id: string }>(items: (T | undefined)[], issues: SceneIssue[]): T[] {
  const seen = new Set<string>();
  return items.filter((item): item is T => {
    if (!item) return false;
    if (seen.has(item.id)) {
      issues.push({ code: 'duplicate-id', subject: item.id, message: 'Another item has the same id; only the first one is shown.' });
      return false;
    }
    seen.add(item.id);
    return true;
  });
}

/**
 * Turns loader output into the scene the renderer reads: projected into metres, sorted, typed. Never throws for bad
 * data; what it had to leave out is listed in `issues`.
 *
 * The frame is the input's, or else `geo` when any actor sample or feature has degrees and `planar` otherwise.
 */
export function buildScene(input: ReplaySceneInput): ReplayScene {
  const issues: SceneIssue[] = [];
  const kind = input.frame?.kind ?? (looksGeo(input) ? 'geo' : 'planar');
  const geo = kind === 'geo';
  const origin = geo ? ((input.frame?.kind === 'geo' && input.frame.origin) || centroid(input)) : undefined;
  const projection = origin ? new LocalMercator(origin) : undefined;
  const project: Projector = projection ? (a, b) => projection.project(a, b) : (a, b) => ({ x: a, y: b });

  const actors = uniqueById((input.actors ?? []).map((a, i) => buildActor(a, i, geo, project, issues)), issues);
  const features = uniqueById((input.features ?? []).map((f) => buildFeature(f, geo, project, issues)), issues);
  const series = uniqueById((input.series ?? []).map((s) => buildSeries(s, issues)), issues);
  const events = uniqueById((input.events ?? []).map((e) => buildEvent(e, issues)), issues).sort((a, b) => a.t - b.t);
  const { start, end } = timeRangeOf(input, actors, events);
  if (actors.length === 0) issues.push({ code: 'empty-scene', message: 'There is no actor to replay.' });
  const timeZero = toEpoch(input.timeZero);

  return {
    frame: geo ? { kind: 'geo', origin } : { kind: 'planar' },
    origin,
    start,
    end,
    timeZero: Number.isFinite(timeZero) ? timeZero : start,
    actors,
    features,
    series,
    events,
    bounds: boundsOf(actors, features),
    issues,
  };
}

function looksGeo(input: ReplaySceneInput): boolean {
  const firstActor = input.actors?.find((a) => rawSamples(a.points, true).some((s) => Number.isFinite(s.a)));
  if (firstActor) return true;
  return (input.features ?? []).some((f) => (f.points ?? []).some((p) => readPosition(p, true)));
}
