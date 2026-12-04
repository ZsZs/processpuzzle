import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { provideTransloco } from '@jsverse/transloco';
import { ObjectStoreService } from '@processpuzzle/base-entity';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { TutorialViewerComponent } from './tutorial-viewer.component';

describe('TutorialViewerComponent', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [TutorialViewerComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideTransloco({ config: { availableLangs: ['en'], defaultLang: 'en' } }),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: (name: string) => name === 'key' ? 'designer-basics' : null } } } },
        { provide: ObjectStoreService, useValue: {} },
        { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { BACKEND_SERVICE_ROOT: 'https://tenant-api' } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('plays the catalog video with its transcript and never queries tenant tutorial entities', () => {
    const fixture = TestBed.createComponent(TutorialViewerComponent);
    const catalogRequest = http.expectOne('/public-artifacts/catalog.json');
    expect(catalogRequest.request.method).toBe('GET');
    catalogRequest.flush({
      catalogVersion: 1,
      artifacts: [{
        id: 'designer-basics',
        type: 'video',
        title: 'Designer basics',
        version: 'v1',
        language: 'en',
        contentType: 'video/mp4',
        path: 'artifacts/video/designer-basics/v1/en/asset',
        metadata: { transcript: 'Welcome to Designer.' },
      }],
    });
    fixture.detectChanges();

    const host = fixture.nativeElement as HTMLElement;
    expect(host.querySelector('video')?.getAttribute('src')).toBe('/public-artifacts/artifacts/video/designer-basics/v1/en/asset');
    expect(host.querySelector('.pp-video-player__text')?.textContent).toContain('Welcome to Designer.');
    http.expectNone((request) => request.url.includes('/entities/processpuzzle-tutorial'));
  });
});