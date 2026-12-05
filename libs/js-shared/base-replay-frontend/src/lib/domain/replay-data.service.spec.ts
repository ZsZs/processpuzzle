import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { firstValueFrom, of } from 'rxjs';
import { beforeEach, describe, expect, it } from 'vitest';
import { ENTITIES_LOADER, provideReplaySceneLoader, ReplayDataRequest, ReplayDataService } from './replay-data.service';
import { ReplaySceneInput } from './scene.types';

const ROOT = 'https://backend/organizations/acme';

function row(id: string, payload: object) {
  return { id, version: 1, entityDefinitionCode: 'x', payload };
}

describe('ReplayDataService', () => {
  let service: ReplayDataService;
  let http: HttpTestingController;

  function configure(...extra: object[]) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { ENTITY_SERVICE_ROOT: ROOT } } }, ...extra],
    });
    service = TestBed.inject(ReplayDataService);
    http = TestBed.inject(HttpTestingController);
  }

  const request = (overrides: Partial<ReplayDataRequest> = {}): ReplayDataRequest => ({ frame: 'planar', ...overrides });
  const onEntity = (entity: string, page = 0): TestRequest => http.expectOne((r) => r.url.includes(`/entities/${entity}`) && r.url.includes(`page=${page}`));

  beforeEach(() => configure());

  it('maps bound collections without querying anything', async () => {
    const input = await firstValueFrom(
      service.load(
        ENTITIES_LOADER,
        request({
          actors: [{ id: 'a', label: 'A', points: [{ t: 0, x: 1, y: 2 }] }],
          features: [{ id: 'm', points: [{ x: 1, y: 1 }] }],
          series: [{ t: 0, direction: 90 }],
          events: [{ id: 'e', t: 5, severity: 'warning' }],
        }),
      ),
    );
    http.verify();
    expect(input.frame).toEqual({ kind: 'planar' });
    expect(input.actors?.[0]).toMatchObject({ id: 'a', label: 'A' });
    expect(input.features?.[0].kind).toBe('point');
    expect(input.series?.[0].samples).toHaveLength(1);
    expect(input.events?.[0].severity).toBe('warning');
  });

  it('is empty when nothing is configured', async () => {
    const input = await firstValueFrom(service.load(undefined, request()));
    http.verify();
    expect(input).toMatchObject({ actors: [], features: [], series: [], events: [] });
  });

  it('queries a source with the scope substituted and maps the flat objects', async () => {
    const result = firstValueFrom(service.load('', request({ scope: 'race-1', actorSource: { entity: 'boat-track', query: 'raceId=={scope}', label: 'boat.name', points: 'track' } })));
    const call = onEntity('boat-track');
    expect(call.request.method).toBe('GET');
    expect(decodeURIComponent(call.request.url)).toContain('rsql=raceId==race-1');
    expect(call.request.url).toContain('size=200');
    call.flush({ content: [row('t1', { boat: { name: 'Gull' }, track: [{ t: 0, x: 0, y: 0 }] })], number: 0, size: 200, totalElements: 1, totalPages: 1 });
    const input = await result;
    expect(input.actors).toEqual([expect.objectContaining({ id: 't1', label: 'Gull', points: [{ t: 0, x: 0, y: 0 }] })]);
  });

  it('reads every page, one after the other', async () => {
    const result = firstValueFrom(service.load(undefined, request({ eventSource: { entity: 'finding' } })));
    onEntity('finding', 0).flush({ content: [row('f1', { t: 1 })], number: 0, size: 1, totalElements: 2, totalPages: 2 });
    onEntity('finding', 1).flush({ content: [row('f2', { t: 2 })], number: 1, size: 1, totalElements: 2, totalPages: 2 });
    const input = await result;
    http.verify();
    expect(input.events?.map((e) => e.id)).toEqual(['f1', 'f2']);
  });

  it('takes a bare array answer as the objects', async () => {
    const result = firstValueFrom(service.load(undefined, request({ featureSource: { entity: 'mark', fixedKind: 'point' } })));
    onEntity('mark').flush([row('m1', { points: [{ x: 1, y: 1 }] })]);
    expect((await result).features?.[0]).toMatchObject({ id: 'm1', kind: 'point' });
  });

  it('treats an empty result as no objects, but fails on a real error', async () => {
    const empty = firstValueFrom(service.load(undefined, request({ eventSource: { entity: 'finding' } })));
    onEntity('finding').flush([]);
    expect((await empty).events).toEqual([]);

    const failing = firstValueFrom(service.load(undefined, request({ actorSource: { entity: 'boat-track' } })));
    onEntity('boat-track').flush('boom', { status: 500, statusText: 'Server Error' });
    await expect(failing).rejects.toBeDefined();
  });

  it('waits for the scope instead of reading every object of the type', async () => {
    const input = await firstValueFrom(service.load(undefined, request({ scope: '', actorSource: { entity: 'boat-track', query: 'raceId=={scope}' } })));
    http.verify();
    expect(input.actors).toEqual([]);
  });

  it('reuses the service of an entity', async () => {
    const first = firstValueFrom(service.load(undefined, request({ actorSource: { entity: 'boat-track' } })));
    onEntity('boat-track').flush({ content: [], number: 0, totalPages: 1 });
    expect((await first).actors).toEqual([]);
    const second = firstValueFrom(service.load(undefined, request({ actorSource: { entity: 'boat-track' } })));
    onEntity('boat-track').flush({ content: [], number: 0, totalPages: 1 });
    expect((await second).actors).toEqual([]);
    http.verify();
  });

  describe('named loaders', () => {
    const scene: ReplaySceneInput = { frame: { kind: 'planar' }, actors: [] };

    beforeEach(() => {
      TestBed.resetTestingModule();
      configure(
        provideReplaySceneLoader({ name: 'observable', load: () => of(scene) }),
        provideReplaySceneLoader({ name: 'promise', load: (r) => Promise.resolve({ ...scene, timeZero: Number(r.scope) }) }),
      );
    });

    it('runs the loader registered under the name, observable or promise', async () => {
      expect(await firstValueFrom(service.load('observable', request()))).toBe(scene);
      expect((await firstValueFrom(service.load('promise', request({ scope: '7' })))).timeZero).toBe(7);
    });

    it('fails for a name nobody registered', async () => {
      await expect(firstValueFrom(service.load('missing', request()))).rejects.toThrow("'missing'");
    });
  });
});
