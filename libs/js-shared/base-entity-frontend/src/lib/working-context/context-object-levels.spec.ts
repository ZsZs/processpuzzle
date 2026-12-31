import { ActivatedRouteSnapshot, UrlSegment } from '@angular/router';
import { describe, expect, it } from 'vitest';
import { CONTEXT_OBJECTS_ROUTE_DATA_KEY, readWorkingContextLevels } from './working-context.url';

/** A snapshot of one route that matched `segments` with its config `path`, the way the router builds one. */
function routeOf(path: string, segments: string[], params: Record<string, string>, data: Record<string, unknown>, parent?: ActivatedRouteSnapshot): ActivatedRouteSnapshot {
  return {
    routeConfig: { path, data },
    url: segments.map((segment) => new UrlSegment(segment, {})),
    params,
    parent,
  } as unknown as ActivatedRouteSnapshot;
}

describe('readWorkingContextLevels for routes that name context objects', () => {
  const analyse = routeOf(
    'race/:contextObject1/lap/:contextObject3/analyse',
    ['race', '70cd', 'lap', '1', 'analyse'],
    { contextObject1: '70cd', contextObject3: '1' },
    { [CONTEXT_OBJECTS_ROUTE_DATA_KEY]: { contextObject1: 'race', contextObject3: 'lap' } },
  );

  it('reports the race and the lap the URL names, outermost first, with their own URLs', () => {
    const levels = readWorkingContextLevels(analyse);

    expect(levels.map(({ name, id }) => ({ name, id }))).toEqual([
      { name: 'race', id: '70cd' },
      { name: 'lap', id: '1' },
    ]);
    expect(levels[0].url).toBe('/race/70cd');
    expect(levels[1].url).toBe('/race/70cd/lap/1');
    expect(levels[1].baseUrl).toBe('/race/70cd');
  });

  it('names no context for a placeholder still unknown', () => {
    const unknown = routeOf('race/:contextObject1/lap/:contextObject3/analyse', ['race', 'unknown', 'lap', 'unknown', 'analyse'], { contextObject1: 'unknown', contextObject3: 'unknown' }, {
      [CONTEXT_OBJECTS_ROUTE_DATA_KEY]: { contextObject1: 'race', contextObject3: 'lap' },
    });

    expect(readWorkingContextLevels(unknown)).toEqual([]);
  });

  it('reports nothing for a route without context objects', () => {
    const plain = routeOf('race/:entityId/details', ['race', '70cd', 'details'], { entityId: '70cd' }, {});

    expect(readWorkingContextLevels(plain)).toEqual([]);
  });
});
