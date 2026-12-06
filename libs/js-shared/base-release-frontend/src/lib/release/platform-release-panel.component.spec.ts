import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { setUpTranslocoTestBed, TranslocoTestConfig } from '@processpuzzle/test-util';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { afterEach, describe, expect, it } from 'vitest';
import { PlatformReleasePanelComponent } from './platform-release-panel.component';

const ORGANIZATION_ROOT = 'https://backend.example.com/organizations/acme';
const PLATFORM_ROOT = 'https://backend.example.com/organizations/_global';

describe('PlatformReleasePanelComponent', () => {
  const testConfig: TranslocoTestConfig = { translations: { en: {} } };
  let http: HttpTestingController;

  async function render(): Promise<void> {
    const result = await setUpTranslocoTestBed(PlatformReleasePanelComponent, testConfig, {
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { BACKEND_SERVICE_ROOT: ORGANIZATION_ROOT } } }],
    });
    http = result.fixture.debugElement.injector.get(HttpTestingController);
    result.fixture.detectChanges();
  }

  afterEach(() => http.verify());

  it('reads what is pending, the steps and the history from the platform organization, not the tenant', async () => {
    await render();

    const pending = http.expectOne(`${PLATFORM_ROOT}/releases/pending`);
    const steps = http.expectOne(`${PLATFORM_ROOT}/releases/pending/steps`);
    const history = http.expectOne(`${PLATFORM_ROOT}/releases`);
    expect([pending.request.method, steps.request.method, history.request.method]).toEqual(['GET', 'GET', 'GET']);
    pending.flush({ changes: [], problems: [] });
    steps.flush([]);
    history.flush([]);
  });
});
