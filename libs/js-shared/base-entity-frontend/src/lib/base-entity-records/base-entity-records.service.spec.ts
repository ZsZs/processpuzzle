import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { BaseEntityRecordsService, RecordsImportReport } from './base-entity-records.service';

const ROOT = 'http://localhost:8080/organizations/acme';

describe('BaseEntityRecordsService', () => {
  let service: BaseEntityRecordsService;
  let controller: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { ENTITY_SERVICE_ROOT: ROOT } } },
      ],
    });
    service = TestBed.inject(BaseEntityRecordsService);
    controller = TestBed.inject(HttpTestingController);
  });

  it('exports one type as a blob from the records export of the organization', () => {
    let received: Blob | undefined;
    service.exportRecords('mime-type').subscribe((blob) => (received = blob));

    const request = controller.expectOne(`${ROOT}/records/export?entities=mime-type`);
    expect(request.request.method).toBe('GET');
    expect(request.request.responseType).toBe('blob');
    request.flush(new Blob(['entities: []']));

    expect(received).toBeInstanceOf(Blob);
  });

  it('posts the file as form data, in the chosen mode and with the dry run flag', () => {
    const file = new File(['entities: []'], 'countries.yaml', { type: 'application/x-yaml' });
    const report: RecordsImportReport = { dryRun: true, mode: 'add', created: 2, items: [] };
    let received: RecordsImportReport | undefined;
    service.importRecords(file, { mode: 'add', dryRun: true }).subscribe((value) => (received = value));

    const request = controller.expectOne(`${ROOT}/records/import?mode=add&dryRun=true`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toBeInstanceOf(FormData);
    expect((request.request.body as FormData).get('file')).toBeInstanceOf(File);
    request.flush(report);

    expect(received).toEqual(report);
  });

  it('sends the real load with the dry run flag off', () => {
    const file = new File(['entities: []'], 'countries.yaml');
    service.importRecords(file, { mode: 'upsert', dryRun: false }).subscribe();

    const request = controller.expectOne(`${ROOT}/records/import?mode=upsert&dryRun=false`);
    expect(request.request.method).toBe('POST');
    request.flush({ dryRun: false, mode: 'upsert', items: [] });
  });

  it('announces an import of a type to whoever shows that type', () => {
    const announced = vi.fn();
    service.imported$.subscribe(announced);

    service.notifyImported('mime-type');

    expect(announced).toHaveBeenCalledWith('mime-type');
  });
});
