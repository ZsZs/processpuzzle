import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { EMPTY_PUBLIC_ARTIFACT_CATALOG, PUBLIC_ARTIFACT_CATALOG_PATH } from './public-artifact';
import { PublicArtifactCatalogService } from './public-artifact-catalog.service';

describe('PublicArtifactCatalogService', () => {
  let service: PublicArtifactCatalogService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(PublicArtifactCatalogService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('reads and parses the shared catalog from the stable same-origin path', async () => {
    const result = firstValueFrom(service.loadCatalog());
    const request = http.expectOne(PUBLIC_ARTIFACT_CATALOG_PATH);
    expect(request.request.method).toBe('GET');
    request.flush({ catalogVersion: 1, artifacts: [] });

    await expect(result).resolves.toEqual({ catalogVersion: 1, artifacts: [] });
  });

  it('treats an unpublished catalog as empty', async () => {
    const result = firstValueFrom(service.loadCatalog());
    http.expectOne(PUBLIC_ARTIFACT_CATALOG_PATH).flush(null, { status: 404, statusText: 'Not Found' });

    await expect(result).resolves.toEqual(EMPTY_PUBLIC_ARTIFACT_CATALOG);
  });

  it('does not hide malformed catalogs or non-404 failures', async () => {
    const malformed = firstValueFrom(service.loadCatalog());
    http.expectOne(PUBLIC_ARTIFACT_CATALOG_PATH).flush({ catalogVersion: 99, artifacts: [] });
    await expect(malformed).rejects.toThrow(/catalogVersion/);

    const unavailable = firstValueFrom(service.loadCatalog());
    http.expectOne(PUBLIC_ARTIFACT_CATALOG_PATH).flush({}, { status: 503, statusText: 'Unavailable' });
    await expect(unavailable).rejects.toMatchObject({ status: 503 });
  });
});