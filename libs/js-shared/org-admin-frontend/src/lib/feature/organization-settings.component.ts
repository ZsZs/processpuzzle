import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatButton } from '@angular/material/button';
import { MatFormField, MatHint, MatLabel } from '@angular/material/form-field';
import { MatOption, MatSelect } from '@angular/material/select';
import { MatProgressBar } from '@angular/material/progress-bar';
import { TranslocoPipe } from '@jsverse/transloco';
import {
  DATE_FORMATS,
  DAYS_OF_WEEK,
  DateFormatSetting,
  DayOfWeekSetting,
  MEASUREMENT_SYSTEMS,
  MeasurementSystemSetting,
  OrganizationSettings,
  OrganizationSettingsService,
  TIME_FORMATS,
  TimeFormatSetting,
} from '../domain/organization-settings.service';

/** Transloco prefix of this screen's texts, in the org-admin scope. */
export const ORGANIZATION_SETTINGS_TRANSLOCO_PREFIX = 'org_admin.settings';

/** The zones the browser knows, which is what the backend's `ZoneId` accepts too. */
export function supportedTimeZones(): string[] {
  return Intl.supportedValuesOf('timeZone');
}

/**
 * The defaults the organization's application works in. An empty choice means "application default" and is saved as
 * an absent field, so clearing a select really returns that setting to the default.
 */
@Component({
  selector: 'pp-organization-settings',
  standalone: true,
  imports: [ReactiveFormsModule, MatButton, MatFormField, MatHint, MatLabel, MatOption, MatProgressBar, MatSelect, TranslocoPipe],
  template: `
    @if (loading()) {
      <mat-progress-bar mode="indeterminate"></mat-progress-bar>
    } @else {
      <section class="organization-settings">
        <h2>{{ 'org_admin.settings.title' | transloco }}</h2>
        <p>{{ 'org_admin.settings.intro' | transloco }}</p>
        <form [formGroup]="form" (ngSubmit)="onSave()">
          <mat-form-field>
            <mat-label>{{ 'org_admin.settings.timeZone' | transloco }}</mat-label>
            <mat-select id="settings-time-zone" formControlName="timeZone">
              <mat-option value="">{{ 'org_admin.settings.applicationDefault' | transloco }}</mat-option>
              @for (zone of timeZones; track zone) {
                <mat-option [value]="zone">{{ zone }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ 'org_admin.settings.timeZoneHint' | transloco }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ 'org_admin.settings.dateFormat' | transloco }}</mat-label>
            <mat-select id="settings-date-format" formControlName="dateFormat">
              <mat-option value="">{{ 'org_admin.settings.applicationDefault' | transloco }}</mat-option>
              @for (format of dateFormats; track format) {
                <mat-option [value]="format">{{ 'org_admin.settings.dateFormats.' + format | transloco }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ 'org_admin.settings.timeFormat' | transloco }}</mat-label>
            <mat-select id="settings-time-format" formControlName="timeFormat">
              <mat-option value="">{{ 'org_admin.settings.applicationDefault' | transloco }}</mat-option>
              @for (format of timeFormats; track format) {
                <mat-option [value]="format">{{ 'org_admin.settings.timeFormats.' + format | transloco }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ 'org_admin.settings.measurementSystem' | transloco }}</mat-label>
            <mat-select id="settings-measurement-system" formControlName="measurementSystem">
              <mat-option value="">{{ 'org_admin.settings.applicationDefault' | transloco }}</mat-option>
              @for (system of measurementSystems; track system) {
                <mat-option [value]="system">{{ 'org_admin.settings.measurementSystems.' + system | transloco }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ 'org_admin.settings.firstDayOfWeek' | transloco }}</mat-label>
            <mat-select id="settings-first-day-of-week" formControlName="firstDayOfWeek">
              <mat-option value="">{{ 'org_admin.settings.applicationDefault' | transloco }}</mat-option>
              @for (day of daysOfWeek; track day) {
                <mat-option [value]="day">{{ 'org_admin.settings.days.' + day | transloco }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (error()) {
            <p id="settings-error" class="organization-settings__error">{{ error() }}</p>
          }
          @if (saved()) {
            <p id="settings-saved">{{ 'org_admin.settings.saved' | transloco }}</p>
          }
          <div>
            <button id="save-settings" type="submit" mat-raised-button color="primary" [disabled]="busy()">
              {{ 'org_admin.settings.save' | transloco }}
            </button>
          </div>
        </form>
      </section>
    }
  `,
  styles: [
    `
      .organization-settings {
        display: flex;
        flex-direction: column;
        padding: 12px 16px;
        max-width: 560px;
      }

      .organization-settings form {
        display: flex;
        flex-direction: column;
      }

      .organization-settings__error {
        color: var(--mat-sys-error, #b3261e);
      }
    `,
  ],
})
export class OrganizationSettingsComponent implements OnInit {
  private readonly service = inject(OrganizationSettingsService);

  readonly timeZones = supportedTimeZones();
  readonly dateFormats = DATE_FORMATS;
  readonly timeFormats = TIME_FORMATS;
  readonly measurementSystems = MEASUREMENT_SYSTEMS;
  readonly daysOfWeek = DAYS_OF_WEEK;

  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly saved = signal(false);
  readonly error = signal('');

  readonly form = inject(FormBuilder).nonNullable.group({
    timeZone: [''],
    dateFormat: ['' as DateFormatSetting | ''],
    timeFormat: ['' as TimeFormatSetting | ''],
    measurementSystem: ['' as MeasurementSystemSetting | ''],
    firstDayOfWeek: ['' as DayOfWeekSetting | ''],
  });

  ngOnInit(): void {
    this.service.find().subscribe({
      next: (settings) => {
        this.form.setValue(toFormValue(settings));
        this.loading.set(false);
      },
      error: (failure: HttpErrorResponse) => {
        this.error.set(failure.error?.errorText ?? failure.message);
        this.loading.set(false);
      },
    });
  }

  onSave(): void {
    this.busy.set(true);
    this.saved.set(false);
    this.error.set('');
    this.service.save(toSettings(this.form.getRawValue())).subscribe({
      next: (settings) => {
        this.form.setValue(toFormValue(settings));
        this.saved.set(true);
        this.busy.set(false);
      },
      error: (failure: HttpErrorResponse) => {
        this.error.set(failure.error?.errorText ?? failure.message);
        this.busy.set(false);
      },
    });
  }
}

type FormValue = ReturnType<OrganizationSettingsComponent['form']['getRawValue']>;

function toFormValue(settings: OrganizationSettings): FormValue {
  return {
    timeZone: settings.timeZone ?? '',
    dateFormat: settings.dateFormat ?? '',
    timeFormat: settings.timeFormat ?? '',
    measurementSystem: settings.measurementSystem ?? '',
    firstDayOfWeek: settings.firstDayOfWeek ?? '',
  };
}

/** An empty choice is left out, which is how the backend is told to clear it. */
export function toSettings(value: FormValue): OrganizationSettings {
  return {
    ...(value.timeZone ? { timeZone: value.timeZone } : {}),
    ...(value.dateFormat ? { dateFormat: value.dateFormat } : {}),
    ...(value.timeFormat ? { timeFormat: value.timeFormat } : {}),
    ...(value.measurementSystem ? { measurementSystem: value.measurementSystem } : {}),
    ...(value.firstDayOfWeek ? { firstDayOfWeek: value.firstDayOfWeek } : {}),
  };
}
