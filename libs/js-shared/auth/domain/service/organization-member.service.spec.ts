import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { TAG_SUGGESTION_SOURCES, type TagSuggestionSource } from '@processpuzzle/base-entity';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { firstValueFrom } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { ORGANIZATION_MEMBER_SUGGESTIONS, OrganizationMemberService, provideOrganizationMemberSuggestions } from './organization-member.service';

const ROOT = 'https://api.example.test/organizations/demo';

function setup(base: Record<string, string> = {}) {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: base } },
      provideOrganizationMemberSuggestions(),
    ],
  });
  return { http: TestBed.inject(HttpTestingController), service: TestBed.inject(OrganizationMemberService) };
}

describe('OrganizationMemberService', () => {
  it('reads the members from the member root and offers their e-mail addresses', async () => {
    const { http, service } = setup({ MEMBER_SERVICE_ROOT: `${ROOT}/` });

    const result = firstValueFrom(service.emails());
    http.expectOne(`${ROOT}/members`).flush([
      { email: 'anna.lee@example.com', firstName: 'Anna', lastName: 'Lee' },
      { email: 'zoe@example.com' },
    ]);

    expect(await result).toEqual(['anna.lee@example.com', 'zoe@example.com']);
  });

  it('falls back to the self-service root when no member root is configured', async () => {
    const { http, service } = setup({ SELF_SERVICE_ROLES_SERVICE_ROOT: ROOT });

    const result = firstValueFrom(service.emails());
    http.expectOne(`${ROOT}/members`).flush([{ email: 'anna.lee@example.com' }]);

    expect(await result).toEqual(['anna.lee@example.com']);
  });

  it('offers nothing, and sends no request, without any organization root', async () => {
    const { http, service } = setup({});

    expect(await firstValueFrom(service.emails())).toEqual([]);
    http.verify();
  });

  it('offers nothing when the members request fails', async () => {
    const { http, service } = setup({ MEMBER_SERVICE_ROOT: ROOT });

    const result = firstValueFrom(service.emails());
    http.expectOne(`${ROOT}/members`).flush('unavailable', { status: 503, statusText: 'Service Unavailable' });

    expect(await result).toEqual([]);
  });

  it('is bound as the organization-members suggestion source', () => {
    setup({});
    const sources = TestBed.inject(TAG_SUGGESTION_SOURCES) as readonly TagSuggestionSource[];

    expect(sources.map((source) => source.key)).toContain(ORGANIZATION_MEMBER_SUGGESTIONS);
  });
});
