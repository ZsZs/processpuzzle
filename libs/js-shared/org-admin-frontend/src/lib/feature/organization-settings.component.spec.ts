import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideTransloco } from '@jsverse/transloco';
import { beforeEach, describe, expect, it } from 'vitest';
import { ORG_ADMIN_SERVICE_ROOT, ORG_KEY, provideOrgAdminTesting } from '../domain/test-organization-user';
import { OrganizationSettingsComponent, toSettings } from './organization-settings.component';

describe('OrganizationSettingsComponent', () => {
  const url = `${ORG_ADMIN_SERVICE_ROOT}/organizations/${ORG_KEY}/settings`;
  let fixture: ComponentFixture<OrganizationSettingsComponent>;
  let controller: HttpTestingController;

  beforeEach(() => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      imports: [OrganizationSettingsComponent],
      providers: [...provideOrgAdminTesting(), provideTransloco({ config: { availableLangs: ['en'], defaultLang: 'en' } })],
    });
    fixture = TestBed.createComponent(OrganizationSettingsComponent);
    controller = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  it('reads the settings of the organization and shows an unset field as the application default', () => {
    controller.expectOne(url).flush({ timeZone: 'Europe/Berlin', measurementSystem: 'METRIC' });

    expect(fixture.componentInstance.loading()).toBe(false);
    expect(fixture.componentInstance.form.getRawValue()).toEqual({ timeZone: 'Europe/Berlin', dateFormat: '', timeFormat: '', measurementSystem: 'METRIC', firstDayOfWeek: '' });
  });

  it('saves every field and leaves out those set back to the application default', () => {
    controller.expectOne(url).flush({ timeZone: 'Europe/Berlin', dateFormat: 'DAY_MONTH_YEAR' });
    const component = fixture.componentInstance;

    component.form.patchValue({ dateFormat: '', timeFormat: 'H24' });
    component.onSave();

    const request = controller.expectOne(url);
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ timeZone: 'Europe/Berlin', timeFormat: 'H24' });
    request.flush({ timeZone: 'Europe/Berlin', timeFormat: 'H24' });
    expect(component.saved()).toBe(true);
  });

  it('reports the backend refusal instead of claiming the save worked', () => {
    controller.expectOne(url).flush({});
    const component = fixture.componentInstance;

    component.onSave();
    controller.expectOne(url).flush({ errorId: 'organization-settings.invalid', errorText: "'Mars/Olympus' is not a time zone id." }, { status: 400, statusText: 'Bad Request' });

    expect(component.error()).toContain('Mars/Olympus');
    expect(component.saved()).toBe(false);
    expect(component.busy()).toBe(false);
  });

  it('turns an empty form into an empty payload', () => {
    controller.expectOne(url).flush({});

    expect(toSettings({ timeZone: '', dateFormat: '', timeFormat: '', measurementSystem: '', firstDayOfWeek: '' })).toEqual({});
  });
});
