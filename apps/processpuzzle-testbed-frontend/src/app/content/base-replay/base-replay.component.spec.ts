import { ComponentFixture } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { setUpTranslocoTestBed, TranslocoTestConfig } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it } from 'vitest';
import { BaseReplayComponent } from './base-replay.component';

describe('BaseReplayComponent', () => {
  const testConfig: TranslocoTestConfig = { translations: { en: {} } };
  let fixture: ComponentFixture<BaseReplayComponent>;

  beforeEach(async () => {
    const result = await setUpTranslocoTestBed(BaseReplayComponent, testConfig, { providers: [provideRouter([])] });
    fixture = result.fixture;
  });

  it('offers the overview and the samples as tabs', () => {
    const links = Array.from(fixture.nativeElement.querySelectorAll('a[mat-tab-link]')) as HTMLAnchorElement[];

    expect(links.map((link) => link.getAttribute('href'))).toEqual(['/overview', '/samples']);
  });
});
