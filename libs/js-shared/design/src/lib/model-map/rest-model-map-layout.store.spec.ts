import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { EXPECTED_ERROR_STATUSES as EXPECTED, RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { beforeEach, describe, expect, it } from 'vitest';
import { RestModelMapLayoutStore } from './rest-model-map-layout.store';

const URL = 'http://localhost:8080/organizations/acme/model-map-layouts/all';

function setUp(baseConfiguration: object = { APP_SERVICE_ROOT: 'http://localhost:8080/organizations/acme' }) {
  TestBed.configureTestingModule({
    providers: [provideHttpClient(), provideHttpClientTesting(), { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: baseConfiguration } }],
  });
  return { store: TestBed.inject(RestModelMapLayoutStore), controller: TestBed.inject(HttpTestingController) };
}

describe('RestModelMapLayoutStore', () => {
  let store: RestModelMapLayoutStore;
  let controller: HttpTestingController;

  beforeEach(() => {
    ({ store, controller } = setUp());
  });

  it('reads the rows of the saved layout back into a map of positions', async () => {
    const loaded = store.load('all');
    controller.expectOne(URL).flush({ view: 'all', positions: [{ elementId: 'entity:order', x: 1, y: 2 }, { elementId: 'rule:r1', x: 3, y: 4 }] });

    expect(await loaded).toEqual({ 'entity:order': { x: 1, y: 2 }, 'rule:r1': { x: 3, y: 4 } });
  });

  it('declares the 404 of a never-arranged view expected, and reads it as nothing saved', async () => {
    const loaded = store.load('all');
    const request = controller.expectOne(URL);
    expect(request.request.context.get(EXPECTED)).toEqual([404]);
    request.flush({}, { status: 404, statusText: 'Not Found' });

    expect(await loaded).toEqual({});
  });

  it('reads any other failure as nothing saved too', async () => {
    const loaded = store.load('all');
    controller.expectOne(URL).flush({}, { status: 500, statusText: 'Server Error' });

    expect(await loaded).toEqual({});
  });

  it('sends the positions as rows keyed by element', async () => {
    const saved = store.save('all', { 'entity:order': { x: 1, y: 2 } });
    const request = controller.expectOne(URL);

    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ positions: [{ elementId: 'entity:order', x: 1, y: 2 }] });
    request.flush({});
    await saved;
  });

  it('lets a failed save through, so the user learns the arrangement was not kept', async () => {
    const saved = store.save('all', {});
    controller.expectOne(URL).flush({}, { status: 403, statusText: 'Forbidden' });

    await expect(saved).rejects.toBeTruthy();
  });

  it('deletes the layout, and counts an already-missing one as forgotten', async () => {
    const cleared = store.clear('all');
    const request = controller.expectOne(URL);
    expect(request.request.method).toBe('DELETE');
    request.flush({}, { status: 404, statusText: 'Not Found' });

    await expect(cleared).resolves.toBeUndefined();
  });

  it('lets any other failure to delete through', async () => {
    const cleared = store.clear('all');
    controller.expectOne(URL).flush({}, { status: 500, statusText: 'Server Error' });

    await expect(cleared).rejects.toBeTruthy();
  });

  it('encodes the view in the path', async () => {
    const loaded = store.load('a b');
    controller.expectOne('http://localhost:8080/organizations/acme/model-map-layouts/a%20b').flush({ positions: [] });

    expect(await loaded).toEqual({});
  });

  it('does nothing without a service root', async () => {
    ({ store, controller } = (TestBed.resetTestingModule(), setUp({})));

    expect(await store.load('all')).toEqual({});
    await store.save('all', {});
    await store.clear('all');
    controller.expectNone(() => true);
  });
});
