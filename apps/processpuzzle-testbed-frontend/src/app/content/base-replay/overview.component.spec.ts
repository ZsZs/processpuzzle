import { HttpClient, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { provideMarkdown } from 'ngx-markdown';
import { describe, expect, it } from 'vitest';
import { OverviewComponent } from './overview.component';

const README_ROOT = 'https://raw.githubusercontent.com/ZsZs/processpuzzle/refs/heads/develop';

describe('OverviewComponent', () => {
  const translations = {
    en: {
      'base-replay.intro_heading': 'ProcessPuzzle Replay',
      'base-replay.frontend_heading': 'Frontend',
      'base-replay.intro_paragraph_1': 'First paragraph',
      'base-replay.intro_paragraph_2': 'Second paragraph',
      'base-replay.intro_frontend_desc': 'About the frontend',
    },
  };

  function render() {
    TestBed.configureTestingModule({
      imports: [OverviewComponent],
      providers: [provideTranslocoTesting({ translations }), provideHttpClient(), provideHttpClientTesting(), provideMarkdown({ loader: HttpClient })],
    });
    const fixture = TestBed.createComponent(OverviewComponent);
    fixture.detectChanges();
    return { fixture, http: TestBed.inject(HttpTestingController) };
  }

  it('introduces the feature and its library', () => {
    const { fixture } = render();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    for (const expected of ['ProcessPuzzle Replay', 'First paragraph', 'Second paragraph', '@processpuzzle/base-replay', 'About the frontend']) {
      expect(text).toContain(expected);
    }
  });

  it('renders the library README from the repository', () => {
    const { http } = render();

    const request = http.expectOne(`${README_ROOT}/libs/js-shared/base-replay-frontend/README.md`);
    expect(request.request.method).toBe('GET');
    http.verify();
  });
});
