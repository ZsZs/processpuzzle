import { ActorInput, DirectionConvention, EventInput, EventSeverity, FeatureInput, FeatureKind, PositionInput, SeriesInput, TimeInput } from './scene.types';

/**
 * Where a source's objects come from: a base-entity definition code and an RSQL query, in which `{scope}` is
 * replaced by the widget's `scope` prop (typically bound to the id of the race, trip or shift being replayed).
 */
export interface EntitySource {
  entity?: string;
  query?: string;
}

/** Dotted attribute paths into one actor object (`boat.sailNumber`); each has a default, see {@link mapActors}. */
export interface ActorMapping extends EntitySource {
  id?: string;
  label?: string;
  color?: string;
  glyph?: string;
  points?: string;
}

export interface FeatureMapping extends EntitySource {
  id?: string;
  label?: string;
  kind?: string;
  /** Used when the objects carry no kind of their own, e.g. a `Mark` entity that is always a point. */
  fixedKind?: FeatureKind;
  points?: string;
  color?: string;
  validFrom?: string;
  validTo?: string;
}

/** One object is one sample; `group` splits the samples into several series (one series when absent). */
export interface SeriesMapping extends EntitySource {
  t?: string;
  direction?: string;
  magnitude?: string;
  group?: string;
  convention?: DirectionConvention;
  label?: string;
}

export interface EventMapping extends EntitySource {
  id?: string;
  t?: string;
  endT?: string;
  kind?: string;
  label?: string;
  actorIds?: string;
  severity?: string;
}

type EntityObject = Record<string, unknown>;

/** The value at a dotted path, or undefined when any step is missing. */
export function valueAt(object: unknown, path: string | undefined): unknown {
  if (!path) return undefined;
  let current: unknown = object;
  for (const key of path.split('.')) {
    if (current === null || typeof current !== 'object') return undefined;
    current = (current as EntityObject)[key];
  }
  return current;
}

function text(object: unknown, path: string | undefined): string | undefined {
  const value = valueAt(object, path);
  if (value === undefined || value === null || value === '') return undefined;
  return typeof value === 'object' ? undefined : String(value);
}

function time(object: unknown, path: string | undefined): TimeInput | undefined {
  const value = valueAt(object, path);
  return typeof value === 'number' || typeof value === 'string' ? value : undefined;
}

/** `{scope}` in a query replaced by the scope, RSQL-quoted when it holds anything but a plain token. */
export function resolveQuery(query: string | undefined, scope: string | undefined): string | undefined {
  if (!query) return undefined;
  if (!query.includes('{scope}')) return query;
  if (scope === undefined || scope === '') return undefined;
  const safe = /^[\w.:-]+$/.test(scope) ? scope : `"${scope.replace(/["\\]/g, '\\$&')}"`;
  return query.replaceAll('{scope}', safe);
}

export function mapActors(objects: readonly unknown[], mapping: ActorMapping = {}): ActorInput[] {
  return objects.map((object, i) => ({
    id: text(object, mapping.id ?? 'id') ?? `actor-${i + 1}`,
    label: text(object, mapping.label ?? 'label'),
    color: text(object, mapping.color ?? 'color'),
    glyph: text(object, mapping.glyph ?? 'glyph'),
    points: (valueAt(object, mapping.points ?? 'points') as ActorInput['points']) ?? [],
  }));
}

function featureKind(value: string | undefined, fixed: FeatureKind | undefined, pointCount: number): FeatureKind {
  if (value === 'point' || value === 'line' || value === 'polygon') return value;
  return fixed ?? (pointCount === 1 ? 'point' : 'line');
}

export function mapFeatures(objects: readonly unknown[], mapping: FeatureMapping = {}): FeatureInput[] {
  return objects.map((object, i) => {
    const raw = valueAt(object, mapping.points ?? 'points');
    const points = (Array.isArray(raw) ? raw : [raw]).filter((p) => p && typeof p === 'object') as PositionInput[];
    return {
      id: text(object, mapping.id ?? 'id') ?? `feature-${i + 1}`,
      kind: featureKind(text(object, mapping.kind ?? 'kind'), mapping.fixedKind, points.length),
      points,
      label: text(object, mapping.label ?? 'label'),
      color: text(object, mapping.color ?? 'color'),
      validFrom: time(object, mapping.validFrom ?? 'validFrom'),
      validTo: time(object, mapping.validTo ?? 'validTo'),
    };
  });
}

export function mapSeries(objects: readonly unknown[], mapping: SeriesMapping = {}): SeriesInput[] {
  const groups = new Map<string, SeriesInput>();
  for (const object of objects) {
    const key = text(object, mapping.group) ?? 'series';
    let series = groups.get(key);
    if (!series) {
      series = { id: key, label: mapping.group ? key : (mapping.label ?? key), convention: mapping.convention ?? 'to', samples: [] };
      groups.set(key, series);
    }
    const magnitude = valueAt(object, mapping.magnitude ?? 'magnitude');
    series.samples.push({
      t: time(object, mapping.t ?? 't') ?? Number.NaN,
      direction: Number(valueAt(object, mapping.direction ?? 'direction')),
      magnitude: magnitude === undefined || magnitude === null ? undefined : Number(magnitude),
    });
  }
  return [...groups.values()];
}

function severity(value: string | undefined): EventSeverity {
  const normalized = value?.toLowerCase();
  return normalized === 'warning' || normalized === 'error' ? normalized : 'info';
}

export function mapEvents(objects: readonly unknown[], mapping: EventMapping = {}): EventInput[] {
  return objects.map((object, i) => {
    const actors = valueAt(object, mapping.actorIds ?? 'actorIds');
    let actorIds: string[] = [];
    if (Array.isArray(actors)) actorIds = actors.map(String);
    else if (actors !== undefined && actors !== null && actors !== '') actorIds = [String(actors)];
    return {
      id: text(object, mapping.id ?? 'id') ?? `event-${i + 1}`,
      t: time(object, mapping.t ?? 't') ?? Number.NaN,
      endT: time(object, mapping.endT ?? 'endT'),
      kind: text(object, mapping.kind ?? 'kind'),
      label: text(object, mapping.label ?? 'label'),
      actorIds,
      severity: severity(text(object, mapping.severity ?? 'severity')),
    };
  });
}
