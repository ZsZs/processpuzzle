import { BaseEntityToolbarComponent } from './base-entity-toolbar.component';
import { HOSTED_SCREENS_SEGMENT, setupContainerComponentTest, TEST_ENTITY_TAB_SEGMENT } from '../../test-setup';
import { By } from '@angular/platform-browser';
import { BaseUrlSegments } from '../base-form-navigator/base-url-segments';
import { TestEntity } from '../test-entity';
import { describe, expect, it, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { BaseEntityRecordsService } from '../base-entity-records/base-entity-records.service';
import { NEVER, of } from 'rxjs';
import { PdfExportService } from '../pdf-service/pdf-export.service';

describe('BaseEntityToolbarComponent', () => {
  describe('sanity tests', () => {
    it('should create', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      expect(component).toBeTruthy();
    });
  });

  describe('template structure contain:', () => {
    it('when small device menu, otherwise buttons', async () => {
      const { fixture, breakpointObserver } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      const matToolbar = fixture.debugElement.query(By.css('mat-toolbar')).nativeElement;
      expect(matToolbar).toBeTruthy();

      let addButton = fixture.debugElement.query(By.css('mat-toolbar button[data-testid="testEntity-new"]')).nativeElement;
      expect(addButton).toBeTruthy();
      let deleteButton = fixture.debugElement.query(By.css('mat-toolbar button[data-testid="testEntity-delete"]')).nativeElement;
      expect(deleteButton).toBeTruthy();

      breakpointObserver.resize(599);
      fixture.detectChanges();
      const menu = fixture.debugElement.query(By.css('mat-toolbar mat-menu')).nativeElement;
      expect(menu).toBeTruthy();

      const menuButton = fixture.debugElement.query(By.css('button[test-id=menu-button]')).nativeElement;
      menuButton.click(); // make menu list visible
      addButton = fixture.debugElement.query(By.css('button[data-testid="testEntity-new"]')).nativeElement;
      expect(addButton).toBeTruthy();
      deleteButton = fixture.debugElement.query(By.css('button[data-testid="testEntity-delete"]')).nativeElement;
      expect(deleteButton).toBeTruthy();
    });

    it('keeps PDF export as a button on a medium screen', async () => {
      const { fixture, breakpointObserver } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      breakpointObserver.resize(800);
      fixture.detectChanges();

      const pdfExportButton = fixture.debugElement.query(By.css('mat-toolbar .toolbar-actions > button[data-testid="testEntity-pdf-export"]')).nativeElement as HTMLElement;
      expect(pdfExportButton.hasAttribute('mat-button')).toBe(true);
      expect(fixture.debugElement.query(By.css('mat-toolbar .toolbar-actions > button[data-testid="testEntity-export-menu"]'))).toBeFalsy();
    });

    it('puts PDF export in the action menu on a small screen', async () => {
      const { fixture, breakpointObserver } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      breakpointObserver.resize(599);
      fixture.detectChanges();

      const actionMenuButton = fixture.debugElement.query(By.css('button[test-id="menu-button"]')).nativeElement as HTMLElement;
      expect(fixture.debugElement.query(By.css('mat-toolbar .toolbar-actions > button[data-testid="testEntity-export-menu"]'))).toBeFalsy();
      expect(fixture.debugElement.query(By.css('mat-toolbar .toolbar-actions > button[data-testid="testEntity-pdf-export"]'))).toBeFalsy();

      actionMenuButton.click();
      fixture.detectChanges();

      expect(document.querySelector('.mat-mdc-menu-panel button[data-testid="testEntity-pdf-export"]')).toBeTruthy();
    });

    it('keeps the actions as icon buttons on a medium screen', async () => {
      const { fixture, breakpointObserver } = await setupContainerComponentTest(BaseEntityToolbarComponent);

      breakpointObserver.resize(800);
      fixture.detectChanges();

      const newButton = fixture.debugElement.query(By.css('mat-toolbar button[data-testid="testEntity-new"]')).nativeElement as HTMLElement;
      expect(newButton.hasAttribute('mat-icon-button')).toBe(true);
      expect(fixture.debugElement.query(By.css('button[test-id=menu-button]'))).toBeFalsy();
    });

    it('moves the query and filter labels inside their fields on a medium or small screen', async () => {
      const { fixture, breakpointObserver } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      const filter = () => fixture.debugElement.query(By.css('input[data-testid="testEntity-filter"]')).nativeElement as HTMLInputElement;
      const query = () => fixture.debugElement.query(By.css('input[data-testid="testEntity-query"]')).nativeElement as HTMLInputElement;
      expect(fixture.debugElement.queryAll(By.css('mat-toolbar label.field-label'))).toHaveLength(2);
      expect(filter().placeholder).toBe('');

      breakpointObserver.resize(800);
      fixture.detectChanges();

      expect(fixture.debugElement.queryAll(By.css('mat-toolbar label.field-label'))).toHaveLength(0);
      expect(filter().placeholder).not.toBe('');
      expect(filter().getAttribute('aria-label')).toBe(filter().placeholder);
      expect(query().placeholder).not.toBe('');
    });

    it('when activated route aint RouteSegments.LIST_ROUTE toolbar is not displayed', async () => {
      const { fixture, formNavigator } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      await formNavigator.navigateToDetails('TestEntity', '1');
      fixture.detectChanges();
      const matToolbar = fixture.debugElement.query(By.css('mat-toolbar'));
      expect(matToolbar).toBeFalsy();
    });

    /**
     * The toolbar acts on the list it sits above, so hosting another entity's list inside one of this entity's
     * container tabs — base-app's Preview tab — must not raise a second toolbar over it. `activeRouteSegment`
     * alone says `LIST_ROUTE` there, because it is a singleton naming the innermost screen in the URL.
     */
    it('is not displayed over another entity’s list hosted inside this entity', async () => {
      const { fixture, formNavigator } = await setupContainerComponentTest(BaseEntityToolbarComponent);

      await formNavigator.navigateToUrl(`/test-entity/1/${TEST_ENTITY_TAB_SEGMENT}/${HOSTED_SCREENS_SEGMENT}/hosted-entity/list`);
      fixture.detectChanges();

      expect(fixture.debugElement.query(By.css('mat-toolbar'))).toBeFalsy();
    });

    it('is displayed over this entity’s own list', async () => {
      const { fixture, formNavigator } = await setupContainerComponentTest(BaseEntityToolbarComponent);

      await formNavigator.navigateToList('TestEntity');
      fixture.detectChanges();

      expect(fixture.debugElement.query(By.css('mat-toolbar'))).toBeTruthy();
    });
  });

  describe('angular lifecycle hooks:', () => {
    it('onInit() takes reference to store from BaseEntityListOptions', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      expect(component.store).toBeTruthy();
    });
  });

  describe('component actions:', () => {
    it('onAddEntity() calls form navigator with id=new', async () => {
      const { component, formNavigator } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>);
      vi.spyOn(formNavigator, 'navigateToDetails');

      (component as BaseEntityToolbarComponent<TestEntity>).onAddEntity();

      expect(formNavigator.navigateToDetails).toHaveBeenCalledWith('TestEntity', BaseUrlSegments.NewEntity);
    });

    it('onDeleteEntities()', async () => {
      // SETUP:
      const { fixture, component } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      component.store.selectEntity('1');
      component.store.selectEntity('2');
      vi.spyOn(component.store, 'delete');
      fixture.detectChanges();

      // EXERCISE:
      (component as BaseEntityToolbarComponent<TestEntity>).onDeleteEntities();

      // VERIFY:
      expect(component.store.delete).toHaveBeenNthCalledWith(1, '1');
      expect(component.store.delete).toHaveBeenNthCalledWith(2, '2');
    });

    it('onEditEntity() opens the current row by its key', async () => {
      const { component, formNavigator } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>);
      vi.spyOn(formNavigator, 'navigateToDetails');
      component.store.setCurrentEntity('2');

      (component as BaseEntityToolbarComponent<TestEntity>).onEditEntity();

      expect(formNavigator.navigateToDetails).toHaveBeenCalledWith('TestEntity', '2');
    });

    it('onEditEntity() does nothing without a current row', async () => {
      const { component, formNavigator } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>);
      vi.spyOn(formNavigator, 'navigateToDetails');
      component.store.clearCurrentEntity();

      (component as BaseEntityToolbarComponent<TestEntity>).onEditEntity();

      expect(formNavigator.navigateToDetails).not.toHaveBeenCalled();
    });

    it('addresses a row by its store key, and by id when the store names none', async () => {
      const { component, formNavigator } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>);
      const row = { id: '7', name: 'seven' } as unknown as TestEntity;
      vi.spyOn(formNavigator, 'navigateToDetails');
      const stub = { currentEntity: () => row, selectedEntities: () => [row], delete: vi.fn() };

      component.store = { ...stub, keyOf: (entity: TestEntity) => `key-${entity.name}` } as never;
      (component as BaseEntityToolbarComponent<TestEntity>).onEditEntity();
      expect(formNavigator.navigateToDetails).toHaveBeenLastCalledWith('TestEntity', 'key-seven');

      component.store = stub as never;
      (component as BaseEntityToolbarComponent<TestEntity>).onEditEntity();
      expect(formNavigator.navigateToDetails).toHaveBeenLastCalledWith('TestEntity', '7');
    });

    it('onDeleteEntities() skips a row that has no key', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>);
      const stub = { selectedEntities: () => [{ name: 'keyless' }], delete: vi.fn(), keyOf: () => undefined };
      component.store = stub as never;

      (component as BaseEntityToolbarComponent<TestEntity>).onDeleteEntities();

      expect(stub.delete).not.toHaveBeenCalled();
    });

    it('shows the PDF export button when the list has entities', async () => {
      const { fixture } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      const pdfButton = fixture.debugElement.query(By.css('button[data-testid="testEntity-pdf-export"]'));
      expect(pdfButton).toBeTruthy();
    });

    it('offers YAML transfer actions for a TypeScript descriptor backed by the Base Entity records API', async () => {
      const { fixture } = await setupContainerComponentTest(BaseEntityToolbarComponent, {}, [], [], { recordsTransferCode: 'test-entity' });

      expect(fixture.debugElement.query(By.css('button[data-testid="testEntity-export-records"]'))).toBeTruthy();
      expect(fixture.debugElement.query(By.css('button[data-testid="testEntity-import-records"]'))).toBeTruthy();
    });

    it('does not offer YAML transfer actions without a Base Entity records API code', async () => {
      const { fixture } = await setupContainerComponentTest(BaseEntityToolbarComponent);

      expect(fixture.debugElement.query(By.css('button[data-testid="testEntity-export-records"]'))).toBeFalsy();
      expect(fixture.debugElement.query(By.css('button[data-testid="testEntity-import-records"]'))).toBeFalsy();
    });

    it('onExportPdf() runs the export with descriptor columns when the dialog is confirmed', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>);
      const dialog = TestBed.inject(MatDialog);
      vi.spyOn(dialog, 'open').mockReturnValue({ afterClosed: () => of({ orientation: 'landscape', pageSize: 'a4', includeFooter: true }) } as ReturnType<MatDialog['open']>);
      const pdfExportService = TestBed.inject(PdfExportService);
      const exportSpy = vi.spyOn(pdfExportService, 'export').mockResolvedValue({ success: true, filename: 'testentity-export.pdf', rowCount: 2 });

      await (component as BaseEntityToolbarComponent<TestEntity>).onExportPdf();

      expect(exportSpy).toHaveBeenCalledTimes(1);
      const [entities, columns] = exportSpy.mock.calls[0];
      expect(entities.length).toBeGreaterThan(0);
      expect(columns.length).toBeGreaterThan(0);
    });

    it('onExportPdf() reports a failed export via the snackbar', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>);
      const dialog = TestBed.inject(MatDialog);
      vi.spyOn(dialog, 'open').mockReturnValue({ afterClosed: () => of({ orientation: 'portrait', pageSize: 'a4', includeFooter: true }) } as ReturnType<MatDialog['open']>);
      vi.spyOn(TestBed.inject(PdfExportService), 'export').mockResolvedValue({ success: false, filename: 'testentity-export.pdf', rowCount: 0, error: 'boom' });
      const snackBarSpy = vi.spyOn(TestBed.inject(MatSnackBar), 'open');

      await (component as BaseEntityToolbarComponent<TestEntity>).onExportPdf();

      expect(snackBarSpy).toHaveBeenCalledWith('boom', undefined, { duration: 4000 });
    });

    it('onExportPdf() does nothing when the dialog is cancelled', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>);
      const dialog = TestBed.inject(MatDialog);
      vi.spyOn(dialog, 'open').mockReturnValue({ afterClosed: () => of(undefined) } as ReturnType<MatDialog['open']>);
      const exportSpy = vi.spyOn(TestBed.inject(PdfExportService), 'export');

      await (component as BaseEntityToolbarComponent<TestEntity>).onExportPdf();

      expect(exportSpy).not.toHaveBeenCalled();
    });

    it('exports records using the transfer code of a TypeScript descriptor', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>, {}, [], [], { recordsTransferCode: 'test-entity' });
      const records = TestBed.inject(BaseEntityRecordsService);
      const exportSpy = vi.spyOn(records, 'exportRecords').mockReturnValue(NEVER);

      (component as BaseEntityToolbarComponent<TestEntity>).onExportRecords();

      expect(exportSpy).toHaveBeenCalledWith('test-entity');
    });

    it('imports records using the transfer code and notifies the matching list', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent<TestEntity>, {}, [], [], { recordsTransferCode: 'test-entity' });
      const records = TestBed.inject(BaseEntityRecordsService);
      const file = new File(['entities: []'], 'test-entity.yaml');
      const report = { dryRun: true, mode: 'add' as const, items: [] };
      const importSpy = vi.spyOn(records, 'importRecords').mockReturnValueOnce(of(report)).mockReturnValueOnce(of({ ...report, dryRun: false }));
      const dialog = TestBed.inject(MatDialog);
      vi.spyOn(dialog, 'open').mockReturnValue({ afterClosed: () => of(true) } as ReturnType<MatDialog['open']>);
      const notifyImportedSpy = vi.spyOn(records, 'notifyImported');

      (component as BaseEntityToolbarComponent<TestEntity>).onImportRecordsFile({ target: { files: [file], value: 'selected' } } as unknown as Event);

      expect(importSpy).toHaveBeenNthCalledWith(1, file, { mode: 'add', dryRun: true });
      expect(importSpy).toHaveBeenNthCalledWith(2, file, { mode: 'add', dryRun: false });
      expect(notifyImportedSpy).toHaveBeenCalledWith('test-entity');
    });

    it('onDoFilter()', async () => {
      // SETUP:
      const { fixture, component } = await setupContainerComponentTest(BaseEntityToolbarComponent);
      vi.spyOn(component.store, 'doFilter');

      //EXERCISE:
      const filterInput = fixture.debugElement.query(By.css('input[data-testid="testEntity-filter"]')).nativeElement;
      filterInput.value = 'A';
      filterInput.dispatchEvent(new KeyboardEvent('keyup', { code: 'A' }));
      fixture.detectChanges();

      // VERIFY:
      expect(component.store.doFilter).toHaveBeenCalledWith('A');
    });
  });

  describe('row-level delete rule:', () => {
    it('does not offer delete when a selected row may not be deleted', async () => {
      const { fixture, component } = await setupContainerComponentTest(BaseEntityToolbarComponent, {}, [], [], { isDeletable: () => false });
      component.store.selectEntity('1');
      fixture.detectChanges();

      expect((component as BaseEntityToolbarComponent<TestEntity>).isDeleteEnabled()).toBe(false);
    });

    it('offers delete when every selected row may be deleted', async () => {
      const { fixture, component } = await setupContainerComponentTest(BaseEntityToolbarComponent, {}, [], [], { isDeletable: () => true });
      component.store.selectEntity('1');
      fixture.detectChanges();

      expect((component as BaseEntityToolbarComponent<TestEntity>).isDeleteEnabled()).toBe(true);
    });
  });

  describe('creatable rule:', () => {
    it('offers New by default', async () => {
      const { component } = await setupContainerComponentTest(BaseEntityToolbarComponent);

      expect((component as BaseEntityToolbarComponent<TestEntity>).isNewEnabled()).toBe(true);
    });

    it('does not offer New for an entity created some other way, and still offers edit', async () => {
      const { fixture, component } = await setupContainerComponentTest(BaseEntityToolbarComponent, {}, [], [], { isCreatable: false });
      component.store.selectEntity('1');
      fixture.detectChanges();

      const toolbar = component as BaseEntityToolbarComponent<TestEntity>;
      expect(toolbar.isNewEnabled()).toBe(false);
      expect(toolbar.isEditEnabled()).toBe(true);
    });
  });
});
