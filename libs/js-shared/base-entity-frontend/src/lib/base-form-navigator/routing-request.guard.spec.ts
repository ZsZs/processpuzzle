import { TestBed } from '@angular/core/testing';
import { provideLocationMocks } from '@angular/common/testing';
import { provideRouter, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { routingRequestGuard } from './routing-request.guard';
import { BaseFormNavigatorSingletonStore } from './base-form-navigator.store';

const ROUTING_REQUEST_STORAGE_KEY = 'pp.baseFormNavigator.routingRequest';

describe('routingRequestGuard', () => {
  const check = (url: string) => TestBed.runInInjectionContext(() => routingRequestGuard({} as never, { url } as RouterStateSnapshot));

  beforeEach(() => {
    sessionStorage.removeItem(ROUTING_REQUEST_STORAGE_KEY);
    TestBed.configureTestingModule({ providers: [provideLocationMocks(), provideRouter([])] });
  });

  it('lets a URL without a context object through, and starts no request', async () => {
    expect(await check('/registration/list')).toBe(true);
    expect(TestBed.inject(BaseFormNavigatorSingletonStore).routingRequest()).toBeUndefined();
  });

  it('redirects a URL that needs a context object to the list offering it, and records the request', async () => {
    const result = await check('/race/unknown/registration/list');

    expect(result).toBeInstanceOf(UrlTree);
    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/race/list');
    expect(TestBed.inject(BaseFormNavigatorSingletonStore).routingRequest()).toBeDefined();
  });
});
