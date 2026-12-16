import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { RUNTIME_CONFIGURATION, serviceRootOf } from '@processpuzzle/util';
import { Observable } from 'rxjs';
import { ORG_ADMIN_ORG_KEY } from './organization-user.service';

export type DateFormatSetting = 'DAY_MONTH_YEAR' | 'MONTH_DAY_YEAR' | 'YEAR_MONTH_DAY';
export type TimeFormatSetting = 'H24' | 'H12';
export type MeasurementSystemSetting = 'METRIC' | 'IMPERIAL';
export type DayOfWeekSetting = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

export const DATE_FORMATS: DateFormatSetting[] = ['DAY_MONTH_YEAR', 'MONTH_DAY_YEAR', 'YEAR_MONTH_DAY'];
export const TIME_FORMATS: TimeFormatSetting[] = ['H24', 'H12'];
export const MEASUREMENT_SYSTEMS: MeasurementSystemSetting[] = ['METRIC', 'IMPERIAL'];
export const DAYS_OF_WEEK: DayOfWeekSetting[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];

/** What an organization's application defaults to. A field that is absent means the application default applies. */
export interface OrganizationSettings {
  timeZone?: string;
  dateFormat?: DateFormatSetting;
  timeFormat?: TimeFormatSetting;
  measurementSystem?: MeasurementSystemSetting;
  firstDayOfWeek?: DayOfWeekSetting;
}

/**
 * `/organizations/{orgKey}/settings`: the defaults the organization's application works in. Readable by every member, because
 * every client needs them to render dates and quantities; writable by administrators only.
 */
@Injectable({ providedIn: 'root' })
export class OrganizationSettingsService {
  private readonly http = inject(HttpClient);
  private readonly url = `${serviceRootOf(inject(RUNTIME_CONFIGURATION), 'ORG_ADMIN_SERVICE_ROOT')}/organizations/${inject(ORG_ADMIN_ORG_KEY)}/settings`;

  find(): Observable<OrganizationSettings> {
    return this.http.get<OrganizationSettings>(this.url);
  }

  /** Replaces every field: one left out is cleared. */
  save(settings: OrganizationSettings): Observable<OrganizationSettings> {
    return this.http.put<OrganizationSettings>(this.url, settings);
  }
}
