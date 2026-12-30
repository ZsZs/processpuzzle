import { describe, expect, it } from 'vitest';
import { switchContextInUrl, WorkingContextRouteLevel } from './working-context.url';

const race = (id: string | undefined, rest: string): WorkingContextRouteLevel => ({
  name: 'race', aggregate: true, id, url: `/races/${id}`, baseUrl: '/races', rest,
});
const lap = (id: string | undefined, url: string, rest: string): WorkingContextRouteLevel => ({
  name: 'lap', aggregate: true, id, url, baseUrl: '/races/r1/lap', rest,
});

describe('switchContextInUrl', () => {
  it('replaces the race and keeps the view and the query, resetting the lap to unknown', () => {
    const levels = [race('r1', '/lap/L1/finish'), lap('L1', '/races/r1/lap/L1', '/finish')];
    expect(switchContextInUrl('/races/r1/lap/L1/finish?tab=2', levels, 'race', 'r2')).toBe('/races/r2/lap/unknown/finish?tab=2');
  });

  it('replaces only the lap segment when the lap is switched', () => {
    const levels = [race('r1', '/lap/L1/finish'), lap('L1', '/races/r1/lap/L1', '/finish')];
    expect(switchContextInUrl('/races/r1/lap/L1/finish', levels, 'lap', 'L2')).toBe('/races/r1/lap/L2/finish');
  });

  it('does not reset a deeper id that only shares a prefix with the one being left', () => {
    const levels = [race('r1', '/lap/L10/finish'), lap('L10', '/races/r1/lap/L10', '/finish')];
    expect(switchContextInUrl('/races/r1/lap/L10/finish', levels, 'race', 'r2')).toBe('/races/r2/lap/unknown/finish');
  });

  it('works on an application context route, which has no deeper level', () => {
    const levels = [race('unknown', '/finish')];
    expect(switchContextInUrl('/races/unknown/finish', levels, 'race', 'r2')).toBe('/races/r2/finish');
  });

  it('returns undefined when the level carries no id, so the caller can open the picker', () => {
    const levels = [race(undefined, '/finish')];
    expect(switchContextInUrl('/races/finish', levels, 'race', 'r2')).toBeUndefined();
  });

  it('returns undefined for a context name the URL does not carry', () => {
    const levels = [race('r1', '/finish')];
    expect(switchContextInUrl('/races/r1/finish', levels, 'boat', 'b1')).toBeUndefined();
  });
});
