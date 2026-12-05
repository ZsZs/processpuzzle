import { LocalMercator } from './local-mercator';
import { ActorInput, EventInput, FeatureInput, LatLon, ReplaySceneInput, SeriesInput, TrackPointInput } from './scene.types';

export interface SyntheticSceneOptions {
  actorCount?: number;
  durationSeconds?: number;
  /** Samples per second. */
  hz?: number;
  waypointCount?: number;
  /** Distance of the waypoints from the origin, in metres. */
  radius?: number;
  origin?: LatLon;
  start?: number;
  /** Same seed, same scene. */
  seed?: number;
}

/** A small deterministic PRNG (mulberry32), so a synthetic scene is reproducible in specs and screenshots. */
export function seededRandom(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

interface Waypoint {
  x: number;
  y: number;
}

const ARRIVAL_M = 15;

function waypointsOf(count: number, radius: number): Waypoint[] {
  return Array.from({ length: count }, (_, i) => {
    const angle = (2 * Math.PI * i) / count + Math.PI / 4;
    return { x: radius * Math.sin(angle), y: radius * Math.cos(angle) };
  });
}

function simulateActor(
  index: number,
  waypoints: Waypoint[],
  options: Required<Omit<SyntheticSceneOptions, 'origin' | 'seed'>>,
  random: () => number,
  projection: LocalMercator,
): { actor: ActorInput; events: EventInput[] } {
  const step = 1 / options.hz;
  const speed = 3 + random() * 2;
  const offset = (random() - 0.5) * 40;
  const delay = Math.floor(random() * 30);
  let x = waypoints[waypoints.length - 1].x + offset;
  let y = waypoints[waypoints.length - 1].y - offset;
  let target = 0;
  let wobble = 0;
  const id = `actor-${index + 1}`;
  const points: TrackPointInput[] = [];
  const events: EventInput[] = [];
  for (let s = delay; s <= options.durationSeconds; s += step) {
    const goal = waypoints[target];
    const dx = goal.x + offset - x;
    const dy = goal.y + offset - y;
    const dist = Math.hypot(dx, dy);
    const t = options.start + Math.round(s * 1000);
    if (dist < ARRIVAL_M) {
      events.push({ id: `${id}-wp-${events.length + 1}`, t, kind: 'waypoint', label: `Actor ${index + 1} passes waypoint ${target + 1}`, actorIds: [id], severity: 'info' });
      target = (target + 1) % waypoints.length;
    }
    wobble = Math.max(-0.4, Math.min(0.4, wobble + (random() - 0.5) * 0.08));
    const heading = Math.atan2(dx, dy) + wobble;
    const v = speed * (0.85 + random() * 0.3) * step;
    x += Math.sin(heading) * v;
    y += Math.cos(heading) * v;
    const { lat, lon } = projection.unproject(x, y);
    points.push({ t, lat: round(lat, 7), lon: round(lon, 7) });
  }
  return { actor: { id, label: `Actor ${index + 1}`, points }, events };
}

function round(value: number, digits: number): number {
  const f = 10 ** digits;
  return Math.round(value * f) / f;
}

function seriesOf(options: Required<Omit<SyntheticSceneOptions, 'origin' | 'seed'>>, random: () => number): SeriesInput {
  const samples = [];
  for (let s = 0; s <= options.durationSeconds; s += 10) {
    const phase = (2 * Math.PI * s) / 600;
    samples.push({ t: options.start + s * 1000, direction: round((200 + 12 * Math.sin(phase) + (random() - 0.5) * 4 + 360) % 360, 1), magnitude: round(5 + 1.5 * Math.cos(phase), 2) });
  }
  return { id: 'reference', label: 'Reference direction', convention: 'from', samples };
}

/**
 * A reproducible scene with no domain in it: actors lapping a ring of waypoints, a slowly turning reference direction,
 * a gate, an area that appears halfway, and events for each waypoint pass plus a few warnings. For the testbed,
 * specs and screenshots; a business starter brings its own generator with real physics.
 */
export function generateSyntheticScene(options: SyntheticSceneOptions = {}): ReplaySceneInput {
  const resolved = {
    actorCount: options.actorCount ?? 8,
    durationSeconds: options.durationSeconds ?? 900,
    hz: options.hz ?? 1,
    waypointCount: options.waypointCount ?? 4,
    radius: options.radius ?? 500,
    start: options.start ?? Date.UTC(2026, 5, 1, 10, 0, 0),
  };
  const origin = options.origin ?? { lat: 46.95, lon: 17.89 };
  const random = seededRandom(options.seed ?? 42);
  const projection = new LocalMercator(origin);
  const waypoints = waypointsOf(resolved.waypointCount, resolved.radius);
  const runs = Array.from({ length: resolved.actorCount }, (_, i) => simulateActor(i, waypoints, resolved, random, projection));

  const toPosition = (w: Waypoint) => projection.unproject(w.x, w.y);
  const gateCenter = waypoints[waypoints.length - 1];
  const features: FeatureInput[] = [
    ...waypoints.map((w, i) => ({ id: `wp-${i + 1}`, kind: 'point' as const, label: `WP ${i + 1}`, points: [toPosition(w)] })),
    { id: 'gate', kind: 'line', label: 'Gate', color: '#c62828', points: [toPosition({ x: gateCenter.x - 60, y: gateCenter.y - 20 }), toPosition({ x: gateCenter.x + 20, y: gateCenter.y - 60 })] },
    {
      id: 'area',
      kind: 'polygon',
      label: 'Area',
      color: '#ef6c00',
      validFrom: resolved.start + (resolved.durationSeconds * 1000) / 2,
      points: [
        { x: -120, y: -80 },
        { x: 120, y: -80 },
        { x: 120, y: 80 },
        { x: -120, y: 80 },
      ].map(toPosition),
    },
  ];
  const warnings: EventInput[] = [1, 2, 3].map((k) => {
    const a = Math.floor(random() * resolved.actorCount) + 1;
    const b = (a % resolved.actorCount) + 1;
    return { id: `warning-${k}`, t: resolved.start + Math.round(resolved.durationSeconds * 250 * k), kind: 'encounter', label: `Actors ${a} and ${b} meet`, actorIds: [`actor-${a}`, `actor-${b}`], severity: 'warning' };
  });

  return {
    frame: { kind: 'geo', origin },
    timeRange: { start: resolved.start, end: resolved.start + resolved.durationSeconds * 1000 },
    timeZero: resolved.start + 60_000,
    actors: runs.map((r) => r.actor),
    features,
    series: [seriesOf(resolved, random)],
    events: [...runs.flatMap((r) => r.events), ...warnings],
  };
}
