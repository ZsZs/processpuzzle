import { Component, computed, inject, input, OnInit } from '@angular/core';
import { EntityPreviewMode } from '../base-entity-definition/entity-preview-mode';
import { CommonModule } from '@angular/common';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatIcon } from '@angular/material/icon';
import { MatButton, MatIconButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltip } from '@angular/material/tooltip';
import { filter, firstValueFrom, switchMap } from 'rxjs';
import { NGXLogger } from 'ngx-logging-kit';
import { BaseEntityRecordsService, RecordsImportReport } from '../base-entity-records/base-entity-records.service';
import { RecordsImportDialog, RecordsImportDialogData } from '../base-entity-records/records-import.dialog';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { MatFormField, MatSuffix } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { MatMenu, MatMenuItem, MatMenuTrigger } from '@angular/material/menu';
import { BaseFormNavigatorSingletonStore, RouteSegments } from '../base-form-navigator/base-form-navigator.store';
import { BaseUrlSegments } from '../base-form-navigator/base-url-segments';
import { LayoutService } from '@processpuzzle/util';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { BaseEntityQueryComponent } from '../base-query/base-entity-query.component';
import { provideTranslocoScope, TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { PdfExportService } from '../pdf-service/pdf-export.service';
import { PdfExportOptionsDialog, PdfExportDialogResult } from '../pdf-service/pdf-export-options.dialog';
import { entityDescriptorToPdfColumns } from '../pdf-service/entity-descriptor-to-pdf-columns';
import type { PdfExportResult } from '../pdf-service/pdf-export.types';

@Component({
  selector: 'base-entity-toolbar',
  standalone: true,
  imports: [CommonModule, MatToolbarModule, MatIcon, MatFormField, MatInput, MatButton, MatIconButton, MatSuffix, MatMenu, MatMenuItem, MatMenuTrigger, MatTooltip, BaseEntityQueryComponent, TranslocoDirective],
  templateUrl: './base-entity-toolbar.component.html',
  styles: [
    `
      .toolbar-inputs {
        display: flex;
        align-items: center;
        gap: 40px;
      }
      .filter-wrapper {
        display: inline-flex;
        align-items: center;
        gap: 8px;
      }
      .field-label {
        font-size: 14px;
        white-space: nowrap;
      }
      .toolbar-actions {
        display: flex;
        align-items: center;
        flex: none;
      }
      /*
       * Medium and small screens: the labels are placeholders, the fields share whatever width the actions
       * leave, and the fields and their suffix buttons are lower. The tokens cascade into the form fields
       * and icon buttons, which are other components' internals.
       */
      .compact .toolbar-inputs {
        flex: 1 1 auto;
        min-width: 0;
        gap: 12px;
        --mat-form-field-container-height: 36px;
        --mat-form-field-container-vertical-padding: 6px;
        --mat-icon-button-state-layer-size: 32px;
      }
      .compact .filter-wrapper,
      .compact .filter-field {
        flex: 1 1 0;
        min-width: 0;
      }
      .compact .filter-field {
        width: 100%;
      }
      .compact .toolbar-spacer {
        flex: 0 0 8px;
      }
    `,
  ],
  providers: [provideTranslocoScope({ scope: 'base_entity', alias: 'base_entity' })],
})
export class BaseEntityToolbarComponent<Entity extends BaseEntity> implements OnInit {
  entityDescriptor = input.required<BaseEntityDescriptor>();
  readonly layoutService = inject(LayoutService);
  protected readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly pdfExportService = inject(PdfExportService);
  private readonly translocoService = inject(TranslocoService);
  private readonly previewMode = inject(EntityPreviewMode);
  private readonly records = inject(BaseEntityRecordsService);
  private readonly logger = inject(NGXLogger);
  /**
   * Whether the type's records can be exported and imported: a metadata-defined type the user may write. A hand-written type,
   * or a type of a common, has none. Administration rights are checked by the server, which answers 403 otherwise.
   */
  protected readonly canTransferRecords = computed(() => {
    const descriptor = this.entityDescriptor();
    return !!descriptor.entityDefinitionCode && !descriptor.isReadOnly;
  });
  store!: BaseEntityStoreApi<Entity>;
  /** A preview of draft definitions over live objects: they may be opened, not created or deleted. */
  isReadOnly = computed(() => this.entityDescriptor().isReadOnly || this.previewMode.isReadOnly(this.entityDescriptor().entityName));
  isDeleteEnabled = computed(
    () =>
      this.store?.selectedEntities().length != 0 &&
      !this.entityDescriptor().isAbstract &&
      !this.isReadOnly() &&
      (this.store?.selectedEntities() ?? []).every((entity) => this.entityDescriptor().isDeletable?.(entity) ?? true),
  );
  isEditEnabled = computed(() => this.store?.selectedEntities().length == 1 && !this.entityDescriptor().isAbstract);
  isNewEnabled = computed(() => !this.entityDescriptor().isAbstract && this.entityDescriptor().isCreatable && !this.isReadOnly());
  isPdfExportEnabled = computed(() => (this.store?.entities().length ?? 0) > 0);
  /**
   * A medium or small screen: the query and filter labels move inside their fields, the controls get lower,
   * and export becomes a menu — still the last action — so the toolbar fits on one row.
   */
  compact = computed(() => !this.layoutService.isLargeDevice());
  /**
   * The toolbar acts on the *list* — filter, new, edit, delete, export — so it belongs to the list screen, and
   * only to the list screen of **this** entity. The second half is what `activeRouteSegment` alone cannot say:
   * being a singleton it names the innermost screen in the URL, so a previewed application's list inside the
   * designer's Preview tab put a second, `App Definition`-flavoured list toolbar above it. See
   * `showsScreenOf`.
   */
  isVisible = computed(() => this.formNavigator.activeRouteSegment() === RouteSegments.LIST_ROUTE && this.formNavigator.showsScreenOf(this.entityDescriptor().entityName));
  isExporting = this.pdfExportService.exporting;

  // region Angular lifecycle hooks
  ngOnInit(): void {
    this.store = this.entityDescriptor().store as BaseEntityStoreApi<Entity>;
    this.formNavigator.setEntityName(this.entityDescriptor().entityName);
  }

  // endregion

  // event handling methods
  onAddEntity() {
    this.formNavigator.navigateToDetails(this.entityDescriptor().entityName, BaseUrlSegments.NewEntity);
  }

  onDeleteEntities() {
    this.store.selectedEntities().forEach((entity) => {
      const key = this.keyOf(entity);
      if (key) void this.store.delete(key);
    });
  }

  onEditEntity() {
    const current = this.store.currentEntity();
    const entityId = current ? this.keyOf(current) : undefined;
    if (entityId) this.formNavigator.navigateToDetails(this.entityDescriptor().entityName, entityId);
  }

  /** The row's key as its store knows it: an embedded row is keyed by its `referenceIdField`, which is not always `id`. */
  private keyOf(entity: Entity): string | undefined {
    return this.store.keyOf?.(entity) ?? entity.id;
  }

  /** Downloads the type's records as the YAML file the backend writes for it. */
  onExportRecords(): void {
    const code = this.entityDescriptor().entityDefinitionCode;
    if (!code) return;
    this.records.exportRecords(code).subscribe({
      next: (blob) => this.downloadFile(blob, `${code}.yaml`),
      error: (error) => this.logger.warn('Records export failed', { code, error }),
    });
  }

  /**
   * Imports a records file the user chose: a dry run first, shown in a dialog, and the load itself only once the user confirms
   * it. A kept import tells the list of the type to reload.
   */
  onImportRecordsFile(event: Event): void {
    const code = this.entityDescriptor().entityDefinitionCode;
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!code || !file) return;
    this.records
      .importRecords(file, { mode: 'add', dryRun: true })
      .pipe(
        switchMap((report: RecordsImportReport) =>
          this.dialog
            .open<RecordsImportDialog, RecordsImportDialogData, boolean>(RecordsImportDialog, { data: { report, fileName: file.name } })
            .afterClosed(),
        ),
        filter((confirmed) => confirmed === true),
        switchMap(() => this.records.importRecords(file, { mode: 'add', dryRun: false })),
      )
      .subscribe({
        next: () => this.records.notifyImported(code),
        error: (error) => this.logger.warn('Records import failed', { code, error }),
      });
  }

  private downloadFile(blob: Blob, fileName: string): void {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = fileName;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 60000);
  }

  async onExportPdf(): Promise<void> {
    const dialogResult = await firstValueFrom(this.dialog.open<PdfExportOptionsDialog, unknown, PdfExportDialogResult | undefined>(PdfExportOptionsDialog, { width: '360px', autoFocus: false }).afterClosed());
    if (!dialogResult) return; // user cancelled

    const locale = this.translocoService.getActiveLang();
    const columns = entityDescriptorToPdfColumns(this.entityDescriptor().attrDescriptors, locale);
    const entities = this.store.entities() as Record<string, unknown>[];
    const result = await this.pdfExportService.export(entities, columns, {
      ...dialogResult,
      title: this.resolveTitle(),
      subtitle: this.translocoService.translate('base_entity.pdf_export.subtitle', { count: entities.length }),
      filename: this.entityDescriptor().entityName.toLowerCase() + '-export',
      locale,
    });
    this.notifyExportResult(result);
  }

  onDoFilter($event: KeyboardEvent) {
    const filterValue = ($event.target as HTMLInputElement).value;
    this.store.doFilter(filterValue);
  }

  onClearFilter(input: HTMLInputElement) {
    input.value = '';
    this.store.doFilter('');
    this.store.load({});
  }

  // endregion

  // public queries and mutators
  isSmallDevice(): boolean {
    return this.layoutService.isSmallDevice();
  }

  // endregion

  // protected, private helper methods
  private resolveTitle(): string {
    const entityTitle = this.entityDescriptor().entityTitle;
    const title = typeof entityTitle === 'function' ? entityTitle() : entityTitle;
    return title || this.entityDescriptor().entityName;
  }

  private notifyExportResult(result: PdfExportResult): void {
    const message = result.success ? this.translocoService.translate<string>('base_entity.pdf_export.success', { count: result.rowCount }) : (result.error ?? this.translocoService.translate<string>('base_entity.pdf_export.failure'));
    this.snackBar.open(message, undefined, { duration: 4000 });
  }

  protected readonly RouteSegments = RouteSegments;
  // endregion
}
