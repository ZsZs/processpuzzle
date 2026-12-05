import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { beforeEach, describe, expect, it } from 'vitest';
import { COUNTRY_CODES } from './countries';
import { CountryCatalog, codesOf } from './country-catalog';

const COUNTRIES_URL = 'http://localhost:8080/organizations/acme/entities/country';

const countryPageRequest = (page: number) => (request: { url: string; params: { get(name: string): string | null } }) =>
  request.url === COUNTRIES_URL && request.params.get('page') === String(page) && request.params.get('size') === '200';

describe('CountryCatalog', () => {
  let catalog: CountryCatalog;
  let controller: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { ENTITY_SERVICE_ROOT: 'http://localhost:8080/organizations/acme' } } },
      ],
    });
    catalog = TestBed.inject(CountryCatalog);
    controller = TestBed.inject(HttpTestingController);
  });

  it('offers the built-in list until the platform records are read', () => {
    expect(catalog.codes()).toEqual(COUNTRY_CODES);
  });

  it('offers the countries the platform records hold once they are read', () => {
    catalog.load();

    controller.expectOne(countryPageRequest(0)).flush({ content: [{ code: 'HU' }, { code: 'AT' }], totalPages: 1 });

    expect(catalog.codes()).toEqual(['HU', 'AT']);
  });

  it('reads every page without exceeding the entity API page-size limit', () => {
    catalog.load();

    controller.expectOne(countryPageRequest(0)).flush({ content: [{ code: 'HU' }], totalPages: 2 });
    controller.expectOne(countryPageRequest(1)).flush({ content: [{ code: 'AT' }], totalPages: 2 });

    expect(catalog.codes()).toEqual(['HU', 'AT']);
  });

  it('keeps the built-in list if a later page cannot be read', () => {
    catalog.load();

    controller.expectOne(countryPageRequest(0)).flush({ content: [{ code: 'HU' }], totalPages: 2 });
    controller.expectOne(countryPageRequest(1)).flush('server error', { status: 500, statusText: 'Internal Server Error' });

    expect(catalog.codes()).toEqual(COUNTRY_CODES);
  });

  it('keeps the built-in list when the records cannot be read', () => {
    catalog.load();

    controller.expectOne(countryPageRequest(0)).flush('not found', { status: 404, statusText: 'Not Found' });

    expect(catalog.codes()).toEqual(COUNTRY_CODES);
  });

  it('keeps the built-in list when the records hold no country', () => {
    catalog.load();

    controller.expectOne(countryPageRequest(0)).flush({ content: [], totalPages: 1 });

    expect(catalog.codes()).toEqual(COUNTRY_CODES);
  });

  it('reads the records once', () => {
    catalog.load();
    catalog.load();

    const requests = controller.match((request) => request.url === COUNTRIES_URL && request.params.get('size') === '200');
    expect(requests).toHaveLength(1);
    requests[0].flush({ content: [{ code: 'HU' }] });
  });

  it('takes the codes of a page or of a bare array, and drops what is not a country code', () => {
    expect(codesOf({ content: [{ code: 'HU' }, { code: 'hu' }, { code: 'HUN' }, { name: 'no code' }] })).toEqual(['HU']);
    expect(codesOf([{ code: 'DE' }])).toEqual(['DE']);
    expect(codesOf(null)).toEqual([]);
    expect(codesOf({ content: 'not a list' })).toEqual([]);
  });
});
