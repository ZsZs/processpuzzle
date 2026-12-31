import { describe, expect, it } from 'vitest';
import { choose, isComplete, openEntitySegment, openListUrl, openOwnerId, requestFor, restoredRequest, staysInChain, targetUrl, type RoutingRequest } from './routing-request';

/** The request a URL needs; the URL of every spec here names an `unknown` segment, so none is absent. */
function requestOf(url: string): RoutingRequest {
  const request = requestFor(url);
  if (!request) throw new Error(`no routing request for ${url}`);
  return request;
}

describe('routing request — the context objects a URL needs', () => {
  it('needs no request for a URL without an unknown segment', () => {
    expect(requestFor('/sailrc-local-2/race-control/registration/list')).toBeUndefined();
  });

  it('asks for the race first, offered by the race list', () => {
    const request = requestOf('/race/unknown/registration/list');

    expect(openListUrl(request)).toBe('/race/list');
    expect(targetUrl(request)).toBe('/race/unknown/registration/list');
    expect(isComplete(request)).toBe(false);
  });

  it('names the entity whose list is open', () => {
    let request = requestOf('/race/unknown/lap/unknown/participant/list');
    expect(openEntitySegment(request)).toBe('race');

    request = choose(request, 'R-1');
    expect(openEntitySegment(request)).toBe('lap');
    expect(openEntitySegment(choose(request, 'L-2'))).toBeUndefined();
  });

  it('chains race then lap for participants, the lap list following the chosen race', () => {
    let request = requestOf('/race/unknown/lap/unknown/participant/list');
    expect(openListUrl(request)).toBe('/race/list');

    request = choose(request, 'R-1');
    expect(openListUrl(request)).toBe('/race/R-1/lap/list');
    expect(targetUrl(request)).toBe('/race/R-1/lap/unknown/participant/list');
    expect(isComplete(request)).toBe(false);
  });

  it('reaches the final URL once every object is chosen, with ids in place', () => {
    let request = requestOf('/race/unknown/lap/unknown/participant/list');
    request = choose(request, 'R-1');
    request = choose(request, 'L 2');

    expect(isComplete(request)).toBe(true);
    expect(openListUrl(request)).toBeUndefined();
    expect(targetUrl(request)).toBe('/race/R-1/lap/L%202/participant/list');
  });

  it('encodes a chosen id and ignores choices once complete', () => {
    let request = choose(requestOf('/race/unknown/registration/list'), 'a/b');
    request = choose(request, 'ignored');

    expect(isComplete(request)).toBe(true);
    expect(targetUrl(request)).toBe('/race/a%2Fb/registration/list');
  });
});

describe('routing request restored from a route', () => {
  it('reopens the context object segment of a filtered list with its id chosen', () => {
    const request = restoredRequest(['race', ':race', 'registration', 'list'], 'race', 'R-1');

    expect(request).toEqual({ segments: ['race', 'unknown', 'registration', 'list'], chosen: [{ index: 1, id: 'R-1' }] });
    expect(openListUrl(request as RoutingRequest)).toBeUndefined();
    expect(targetUrl(request as RoutingRequest)).toBe('/race/R-1/registration/list');
  });

  it('restores nothing when the segment before the parameter is not the context, or the id is still open', () => {
    expect(restoredRequest(['race', ':race', 'registration', 'list'], 'lap', 'R-1')).toBeUndefined();
    expect(restoredRequest(['registration', ':race', 'list'], 'race', 'R-1')).toBeUndefined();
    expect(restoredRequest(['race', ':race', 'registration', 'list'], 'race', 'unknown')).toBeUndefined();
  });
});

describe('routing request route predicates', () => {
  const request = requestOf('/race/unknown/registration/list');

  it('recognizes paths under the context-object route root', () => {
    expect(staysInChain(request, '/race/list')).toBe(true);
    expect(staysInChain(request, '/race/new')).toBe(true);
    expect(staysInChain(request, '/race/R-1/details')).toBe(true);
  });

  it('rejects paths outside the context-object route root', () => {
    expect(staysInChain(request, '/registration/list')).toBe(false);
    expect(staysInChain(request, '/race-calendar/list')).toBe(false);
    expect(staysInChain(request, '/racetrack/list')).toBe(false);
  });
});

describe('routing request — the owner of the open context object', () => {
  it('is the id before the entity of the open placeholder, chosen or named by the URL', () => {
    expect(openOwnerId(requestOf('/race/unknown/lap/unknown/start'))).toBeUndefined();
    expect(openOwnerId(choose(requestOf('/race/unknown/lap/unknown/start'), 'r1'))).toBe('r1');
    expect(openOwnerId(requestOf('/race/r%202/lap/unknown/start'))).toBe('r 2');
  });
});
