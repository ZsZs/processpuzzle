import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideLocationMocks } from '@angular/common/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { BaseFormNavigatorSingletonStore } from './base-form-navigator.store';

const ROUTING_REQUEST_STORAGE_KEY = 'pp.baseFormNavigator.routingRequest';

@Component({
  selector: 'dummy-component',
  template: ` <div></div>`,
  standalone: true,
})
class DummyComponent {}

describe('BaseFormNavigatorSingletonStore — routing request', () => {
  let router: Router;
  let store: InstanceType<typeof BaseFormNavigatorSingletonStore>;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      providers: [
        provideLocationMocks(),
        provideRouter([
          { path: 'home', component: DummyComponent },
          { path: 'race/list', component: DummyComponent },
          { path: 'race/new', component: DummyComponent },
          { path: 'race/:id/registration/list', component: DummyComponent },
          { path: 'race/:id/registration/details', component: DummyComponent },
          { path: 'race/:id/state', component: DummyComponent },
          { path: 'race/:id/workflow', component: DummyComponent },
          { path: 'registration/new/details', component: DummyComponent },
          { path: 'race/:id/lap/list', component: DummyComponent },
          { path: 'race/:id/lap/:lapId/participant/list', component: DummyComponent },
          { path: 'registration/list', component: DummyComponent },
          { path: 'race-calendar/list', component: DummyComponent },
        ]),
      ],
    }).compileComponents();
    await RouterTestingHarness.create('home');
    router = TestBed.inject(Router);
    store = TestBed.inject(BaseFormNavigatorSingletonStore);
  });

  it('starts nothing for a URL that needs no context object', async () => {
    expect(await store.startRoutingRequest('/registration/list')).toBe(false);
    expect(store.routingRequest()).toBeUndefined();
  });

  it('opens the race list for a registration list that needs a race, and keeps the request there', async () => {
    expect(await store.startRoutingRequest('/race/unknown/registration/list')).toBe(true);

    expect(router.url).toBe('/race/list');
    expect(store.routingRequest()).toBeDefined();
  });

  it('continues to the target with the chosen race, and keeps the finished request', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');

    expect(router.url).toBe('/race/R-1/registration/list');
    expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);
  });

  it('keeps a finished request through details, state, workflow, and other navigation', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');

    await router.navigateByUrl('/race/R-1/registration/details');
    expect(store.routingRequest()).toBeDefined();

    await router.navigateByUrl('/race/R-1/state');
    expect(store.routingRequest()).toBeDefined();

    await router.navigateByUrl('/race/R-1/workflow');
    expect(store.routingRequest()).toBeDefined();

    await router.navigateByUrl('/race/R-1/registration/list');
    expect(store.routingRequest()).toBeDefined();
  });

  it('ends a finished request when a normal route is requested', async () => {
    await store.startRoutingRequest('/race/unknown/lap/unknown/participant/list');
    await store.chooseRoutingContext('R-1');
    await store.chooseRoutingContext('L-2');
    expect(store.routingRequest()).toBeDefined();

    await router.navigateByUrl('/race/list');

    expect(store.routingRequest()).toBeUndefined();
    expect(sessionStorage.getItem(ROUTING_REQUEST_STORAGE_KEY)).toBeNull();
  });

  it('ends a finished request for a normal route of another entity', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');

    await router.navigateByUrl('/registration/list');

    expect(store.routingRequest()).toBeUndefined();
  });

  it('ends a finished request when the navigator itself lands on the bare list of another entity', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');
    expect(store.routingRequest()).toBeDefined();

    await store.navigateToUrl('/registration/list');

    expect(router.url).toBe('/registration/list');
    expect(store.routingRequest()).toBeUndefined();
    expect(sessionStorage.getItem(ROUTING_REQUEST_STORAGE_KEY)).toBeNull();
  });

  it('ends a waiting request when a normal route is requested from outside its chain', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await router.navigateByUrl('/home');
    expect(store.routingRequest()).toBeUndefined();
  });

  it('ends a request still waiting for its second choice when the list of the first choice is requested as a normal route', async () => {
    await store.startRoutingRequest('/race/unknown/lap/unknown/participant/list');
    await store.chooseRoutingContext('R-1');
    expect(router.url).toBe('/race/R-1/lap/list');
    expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);

    await router.navigateByUrl('/race/list');

    expect(store.routingRequest()).toBeUndefined();
    expect(sessionStorage.getItem(ROUTING_REQUEST_STORAGE_KEY)).toBeNull();
  });

  it('keeps a finished request through the create form of its list, and returns to the list with it', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');

    await store.navigateToUrl('/registration/new/details');
    expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);

    await store.navigateBack();
    expect(router.url).toBe('/race/R-1/registration/list');
    expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);
  });

  it('ends a finished request when a tab opens the list of one of its chosen objects', async () => {
    await store.startRoutingRequest('/race/unknown/lap/unknown/participant/list');
    await store.chooseRoutingContext('R-1');
    await store.chooseRoutingContext('L-2');

    await store.navigateToUrl('/race/R-1/lap/list');

    expect(store.routingRequest()).toBeUndefined();
  });

  it('keeps a request whose own target is the list being opened', async () => {
    await store.startRoutingRequest('/race/unknown/lap/list');
    await store.chooseRoutingContext('R-1');
    await store.navigateToUrl('/race/R-1/state');
    await store.navigateToUrl('/race/R-1/lap/list');

    expect(store.routingRequest()).toBeDefined();
  });

  it('keeps the request while the navigator shows a record outside its chain', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');
    await store.navigateToUrl('/home');

    expect(store.routingRequest()).toBeDefined();
  });

  it('keeps the request while a list is open only to pick a value for a form', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    store.beginRoundTrip();
    await store.navigateToUrl('/registration/list');

    expect(store.routingRequest()).toBeDefined();
  });

  it('replaces a chosen object, dropping the choices below it', async () => {
    await store.startRoutingRequest('/race/unknown/lap/unknown/participant/list');
    await store.chooseRoutingContext('R-1');
    await store.chooseRoutingContext('L-2');

    expect(await store.rechooseRoutingContext('race', 'R-9')).toBe(true);

    expect(router.url).toBe('/race/R-9/lap/list');
    expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-9' }]);
  });

  it('asks again for a chosen object that is cleared', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');

    expect(await store.rechooseRoutingContext('race')).toBe(true);

    expect(router.url).toBe('/race/list');
    expect(store.routingRequest()?.chosen).toEqual([]);
  });

  it('replaces a finished request when another routing is requested', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');
    await store.startRoutingRequest('/race/unknown/lap/unknown/participant/list');

    expect(store.routingRequest()?.segments).toEqual(['race', 'unknown', 'lap', 'unknown', 'participant', 'list']);
    expect(store.routingRequest()?.chosen).toEqual([]);
  });

  it('chains race then lap, carrying the chosen race to the lap list', async () => {
    await store.startRoutingRequest('/race/unknown/lap/unknown/participant/list');
    await store.chooseRoutingContext('R-1');

    expect(router.url).toBe('/race/R-1/lap/list');
    expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);

    await store.chooseRoutingContext('L-2');

    expect(router.url).toBe('/race/R-1/lap/L-2/participant/list');
    expect(store.routingRequest()?.chosen).toHaveLength(2);
  });

  it('keeps the request while a new object is created, and resolves it on save', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.navigateToUrl('/race/new');

    expect(store.routingRequest()).toBeDefined();

    await store.chooseRoutingContext('NEW-1');

    expect(router.url).toBe('/race/NEW-1/registration/list');
    expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'NEW-1' }]);
  });

  it('keeps the request on a navigation inside its chain that the store did not make', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await router.navigateByUrl('/race/list');

    expect(store.routingRequest()).toBeDefined();
  });

  it('ends the request when cleared explicitly', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    store.clearRoutingRequest();

    expect(store.routingRequest()).toBeUndefined();
    expect(sessionStorage.getItem(ROUTING_REQUEST_STORAGE_KEY)).toBeNull();
  });

  it('restores the request from tab-scoped storage after a page refresh', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');

    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      providers: [provideLocationMocks(), provideRouter([{ path: 'race/:id/workflow', component: DummyComponent }])],
    }).compileComponents();
    const refreshedStore = TestBed.inject(BaseFormNavigatorSingletonStore);
    const refreshedRouter = TestBed.inject(Router);
    await refreshedRouter.navigateByUrl('/race/R-1/workflow');

    expect(refreshedStore.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);
  });
});

describe('BaseFormNavigatorSingletonStore — refreshed page', () => {
  beforeEach(() => sessionStorage.clear());

  /** A page load with a request waiting for a race, last seen on `lastUrl`. */
  async function loadPage(url: string, lastUrl: string) {
    sessionStorage.setItem(ROUTING_REQUEST_STORAGE_KEY, JSON.stringify({ segments: ['race', 'unknown', 'registration', 'list'], chosen: [] }));
    sessionStorage.setItem('pp.baseFormNavigator.routingRequestUrl', lastUrl);
    TestBed.configureTestingModule({
      providers: [provideLocationMocks(), provideRouter(['club/:id/details', 'race/list', 'race/:id/lap/list'].map((path) => ({ path, component: DummyComponent })))],
    });
    const store = TestBed.inject(BaseFormNavigatorSingletonStore);
    await TestBed.inject(Router).navigateByUrl(url);
    return store;
  }

  it('keeps the request when a page outside its chain is refreshed', async () => {
    expect((await loadPage('/club/C-1/details', '/club/C-1/details')).routingRequest()).toBeDefined();
  });

  it('keeps the request when the list offering the choice is refreshed', async () => {
    expect((await loadPage('/race/list', '/race/list')).routingRequest()).toBeDefined();
  });

  it('ends the request when another list is typed into the same browser tab', async () => {
    expect((await loadPage('/race/R-1/lap/list', '/race/list')).routingRequest()).toBeUndefined();
  });

  describe('on an entity mounted below a context object by one route, race/:race/registration', () => {
    async function openRegistrations() {
      const screens = (path: string, data: Record<string, unknown> = {}) => ({
        path,
        data: { entityName: 'Registration', ...data },
        children: [
          { path: 'list', component: DummyComponent },
          { path: ':entityId/details', component: DummyComponent },
          { path: ':entityId/states', component: DummyComponent },
        ],
      });
      TestBed.configureTestingModule({
        providers: [provideLocationMocks(), provideRouter([{ path: 'race/list', component: DummyComponent }, screens('race/:race/registration', { filterByContext: 'race' }), screens('registration')])],
      });
      const store = TestBed.inject(BaseFormNavigatorSingletonStore);
      store.registerTabSegments(['states']);
      return { store, router: TestBed.inject(Router) };
    }

    it('keeps the race and the request from the list to the details, the state tab and back', async () => {
      const { store, router } = await openRegistrations();
      await store.startRoutingRequest('/race/unknown/registration/list');
      await store.chooseRoutingContext('R-1');

      await store.navigateToDetails('Registration', 'G-1');
      expect(router.url).toBe('/race/R-1/registration/G-1/details');
      await store.navigateToTab('Registration', 'G-1', 'states');
      expect(router.url).toBe('/race/R-1/registration/G-1/states');
      await store.navigateToList('Registration');

      expect(router.url).toBe('/race/R-1/registration/list');
      expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);
    });

    it('restores the request from a link to a record, and keeps it on the way to the list', async () => {
      const { store, router } = await openRegistrations();
      await router.navigateByUrl('/race/R-1/registration/G-1/details');
      expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);

      await store.navigateToList('Registration');

      expect(router.url).toBe('/race/R-1/registration/list');
      expect(store.routingRequest()).toBeDefined();
    });
  });

  it('restores the request of a filtered list from its URL on the first navigation', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideLocationMocks(),
        provideRouter([
          { path: 'race/:race/registration/list', component: DummyComponent, data: { filterByContext: 'race' } },
          { path: 'race/list', component: DummyComponent },
        ]),
      ],
    });
    const store = TestBed.inject(BaseFormNavigatorSingletonStore);
    const router = TestBed.inject(Router);

    await router.navigateByUrl('/race/R-1/registration/list');

    expect(store.routingRequest()?.chosen).toEqual([{ index: 1, id: 'R-1' }]);
  });
});
