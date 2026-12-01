import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { DefinitionExchangeStore, ORGANIZATION_SCOPE } from './definition-exchange.store';
import { DraftImportReport, ExportReport } from './starter';
import { StarterService } from './starter.service';

const exportReport: ExportReport = {
  scope: 'starter:inv',
  id: 'inv',
  version: '0.1.4',
  files: [{ path: 'entities/inv-item.yaml', kind: 'entity' }],
  notReleased: [{ kind: 'entity', key: 'inv-new' }],
  carried: [],
  warnings: [],
};
const wouldApply: DraftImportReport = { dryRun: true, status: 'would-apply', scope: 'organization', items: [{ kind: 'entity', key: 'boat', action: 'replace' }] };
const applied: DraftImportReport = { ...wouldApply, dryRun: false, status: 'applied' };
const refused: DraftImportReport = {
  dryRun: true,
  status: 'rejected',
  errors: [{ message: 'The scope holds unreleased work' }],
  pendingDrafts: [{ kind: 'entity', key: 'boat', change: 'changed' }],
};
const file = new File(['zip'], 'export.zip', { type: 'application/zip' });

describe('DefinitionExchangeStore', () => {
  let service: {
    exportReport: ReturnType<typeof vi.fn>;
    downloadExport: ReturnType<typeof vi.fn>;
    importDefinitions: ReturnType<typeof vi.fn>;
  };
  let store: InstanceType<typeof DefinitionExchangeStore>;

  beforeEach(() => {
    service = { exportReport: vi.fn(), downloadExport: vi.fn(), importDefinitions: vi.fn() };
    TestBed.configureTestingModule({ providers: [DefinitionExchangeStore, { provide: StarterService, useValue: service }] });
    store = TestBed.inject(DefinitionExchangeStore);
  });

  describe('export', () => {
    it('starts on the whole organization and asks for its report without a version', async () => {
      service.exportReport.mockReturnValueOnce(of({ ...exportReport, scope: 'organization' }));

      await store.loadExportReport();

      expect(store.scope()).toBe(ORGANIZATION_SCOPE);
      expect(service.exportReport).toHaveBeenCalledWith('organization', undefined);
      expect(store.exportReport()?.files).toHaveLength(1);
    });

    it('passes the proposed version of a starter and forgets the report when the pick changes', async () => {
      service.exportReport.mockReturnValueOnce(of(exportReport));
      store.selectScope('starter:inv');
      store.setVersion(' 0.2.0 ');

      await store.loadExportReport();
      expect(service.exportReport).toHaveBeenCalledWith('starter:inv', '0.2.0');
      expect(store.exportReport()).toEqual(exportReport);

      store.setVersion('0.3.0');
      expect(store.exportReport()).toBeUndefined();
      store.selectScope(ORGANIZATION_SCOPE);
      expect(store.version()).toBe('');
    });

    it('hands over the file the server made, or nothing and the error', async () => {
      const blob = new Blob(['zip']);
      service.downloadExport.mockReturnValueOnce(of({ blob, fileName: 'inv-0.1.4.zip' }));
      await expect(store.download()).resolves.toEqual({ blob, fileName: 'inv-0.1.4.zip' });

      service.downloadExport.mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 403, statusText: 'Forbidden' })));
      await expect(store.download()).resolves.toBeUndefined();
      expect(store.error()).toBeTruthy();
      expect(store.isBusy()).toBe(false);
    });

    it('shows the error of a report that could not be made', async () => {
      service.exportReport.mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 404, statusText: 'Not Found' })));

      await store.loadExportReport();

      expect(store.exportReport()).toBeUndefined();
      expect(store.error()).toBeTruthy();
    });
  });

  describe('import', () => {
    it('cannot preview or import before a file is picked', () => {
      expect(store.canPreviewImport()).toBe(false);
      expect(store.canApplyImport()).toBe(false);
    });

    it('imports only what the preview of this file and this discard choice showed', async () => {
      store.chooseFile(file);
      expect(store.canPreviewImport()).toBe(true);
      expect(store.canApplyImport()).toBe(false);
      service.importDefinitions.mockReturnValueOnce(of(wouldApply));

      await store.previewImport();
      expect(service.importDefinitions).toHaveBeenCalledWith(file, true, false);
      expect(store.canApplyImport()).toBe(true);

      store.setDiscardDrafts(true);
      expect(store.importPreview()).toBeUndefined();
      expect(store.canApplyImport()).toBe(false);

      service.importDefinitions.mockReturnValueOnce(of(wouldApply)).mockReturnValueOnce(of(applied));
      await store.previewImport();
      await store.applyImport();
      expect(service.importDefinitions).toHaveBeenLastCalledWith(file, false, true);
      expect(store.importReport()?.status).toBe('applied');
      expect(store.canApplyImport()).toBe(false);
    });

    it('does not import after a refused preview, and keeps the list of what is in the way', async () => {
      store.chooseFile(file);
      service.importDefinitions.mockReturnValueOnce(of(refused));

      await store.previewImport();

      expect(store.canApplyImport()).toBe(false);
      expect(store.importReport()?.pendingDrafts).toHaveLength(1);
    });

    it('drops the reports when another file is picked', async () => {
      store.chooseFile(file);
      service.importDefinitions.mockReturnValueOnce(of(wouldApply));
      await store.previewImport();

      store.chooseFile(new File(['other'], 'other.zip'));

      expect(store.importReport()).toBeUndefined();
    });

    it('shows a failure that carried no report', async () => {
      store.chooseFile(file);
      service.importDefinitions.mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 403, statusText: 'Forbidden' })));

      await store.previewImport();

      expect(store.error()).toBeTruthy();
      expect(store.isBusy()).toBe(false);
    });
  });
});
