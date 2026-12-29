import { HttpClient } from '@angular/common/http';
import { EnvironmentProviders, inject, Injectable, makeEnvironmentProviders } from '@angular/core';
import { TAG_SUGGESTION_SOURCES } from '@processpuzzle/base-entity';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { catchError, map, Observable, of } from 'rxjs';
import { organizationRoot } from './self-service-roles.service';

/**
 * The suggestion source of the organization's members, named by a DROPDOWN's `suggestionSource`: each enabled member's
 * e-mail address, which is what a member-picking attribute stores.
 */
export const ORGANIZATION_MEMBER_SUGGESTIONS = 'organization-members';

interface OrganizationMemberDto {
  readonly email: string;
}

/**
 * The members of the signed-in user's organization — `GET {root}/members`, open to every member. Without an
 * organization root, or when the request fails, the list is empty and the dropdown offers only its own values.
 */
@Injectable({ providedIn: 'root' })
export class OrganizationMemberService {
  private readonly http = inject(HttpClient);
  private readonly runtimeConfiguration = inject(RUNTIME_CONFIGURATION, { optional: true });

  /** Uses `MEMBER_SERVICE_ROOT`, or — when that is not configured — the self-service root, as the role catalog does. */
  emails(): Observable<readonly string[]> {
    const root = organizationRoot(this.runtimeConfiguration, 'MEMBER_SERVICE_ROOT') || organizationRoot(this.runtimeConfiguration);
    if (!root) return of([]);
    return this.http.get<OrganizationMemberDto[]>(`${root}/members`).pipe(
      map((members) => members.map((member) => member.email)),
      catchError(() => of([])),
    );
  }
}

/** Offers the organization's members to every DROPDOWN that names {@link ORGANIZATION_MEMBER_SUGGESTIONS}. */
export function provideOrganizationMemberSuggestions(): EnvironmentProviders {
  return makeEnvironmentProviders([
    {
      provide: TAG_SUGGESTION_SOURCES,
      multi: true,
      useFactory: () => {
        const members = inject(OrganizationMemberService);
        return { key: ORGANIZATION_MEMBER_SUGGESTIONS, suggestions: () => members.emails() };
      },
    },
  ]);
}
