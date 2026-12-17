import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideLocationMocks } from '@angular/common/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { BaseFormNavigatorSingletonStore } from './base-form-navigator.store';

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
    await TestBed.configureTestingModule({
      providers: [
        provideLocationMocks(),
        provideRouter([
          { path: 'home', component: DummyComponent },
          { path: 'race/list', component: DummyComponent },
          { path: 'race/new', component: DummyComponent },
          { path: 'race/:id/registration/list', component: DummyComponent },
          { path: 'race/:id/registration/details', component: DummyComponent },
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

  it('keeps a finished request on the pages of the chosen object, and ends it on a page of none', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');

    await router.navigateByUrl('/race/R-1/registration/details');
    expect(store.routingRequest()).toBeDefined();

    await router.navigateByUrl('/race/list');
    expect(store.routingRequest()).toBeUndefined();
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

  it('ends a finished request when another object is asked for outside it', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await store.chooseRoutingContext('R-1');
    await router.navigateByUrl('/registration/list');

    expect(store.routingRequest()).toBeUndefined();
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

  it('ends the request on a navigation outside its chain, such as a sidenav item', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await router.navigateByUrl('/registration/list');

    expect(store.routingRequest()).toBeUndefined();
  });

  it('ends the request on a navigation inside its chain that the store did not make, such as a sidenav item', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    await router.navigateByUrl('/race/list');

    expect(store.routingRequest()).toBeUndefined();
  });

  it('ends the request when cleared explicitly', async () => {
    await store.startRoutingRequest('/race/unknown/registration/list');
    store.clearRoutingRequest();

    expect(store.routingRequest()).toBeUndefined();
  });
});

describe('BaseFormNavigatorSingletonStore — refreshed page', () => {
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
