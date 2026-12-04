import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogActions, MatDialogClose, MatDialogContent, MatDialogTitle } from '@angular/material/dialog';
import { MatButton } from '@angular/material/button';
import { TranslocoPipe } from '@jsverse/transloco';
import { RecordsImportReport } from './base-entity-records.service';

export interface RecordsImportDialogData {
  /** The dry run of the file: what an import would do. */
  report: RecordsImportReport;
  fileName: string;
}

/**
 * Shows what importing a records file would do, before anything is kept. An import is all or nothing, so a file with a refused
 * record cannot be imported and the dialog says which records were refused.
 */
@Component({
  selector: 'pp-records-import-dialog',
  imports: [MatButton, MatDialogActions, MatDialogClose, MatDialogContent, MatDialogTitle, TranslocoPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ 'base_entity.records.import.title' | transloco: { file: data.fileName } }}</h2>
    <mat-dialog-content>
      <ul class="records-import-counts" data-testid="records-import-counts">
        <li>{{ 'base_entity.records.import.created' | transloco }}: {{ data.report.created ?? 0 }}</li>
        <li>{{ 'base_entity.records.import.updated' | transloco }}: {{ data.report.updated ?? 0 }}</li>
        <li>{{ 'base_entity.records.import.already_present' | transloco }}: {{ data.report.alreadyPresent ?? 0 }}</li>
        <li>{{ 'base_entity.records.import.rejected' | transloco }}: {{ data.report.rejected ?? 0 }}</li>
      </ul>
      @if (refused()) {
        <p role="alert" data-testid="records-import-refused">{{ 'base_entity.records.import.refused' | transloco }}</p>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button type="button" mat-button [mat-dialog-close]="false" data-testid="records-import-cancel">
        {{ 'base_entity.records.import.cancel' | transloco }}
      </button>
      <button type="button" mat-raised-button color="primary" [mat-dialog-close]="true" [disabled]="refused()" data-testid="records-import-confirm">
        {{ 'base_entity.records.import.confirm' | transloco }}
      </button>
    </mat-dialog-actions>
  `,
})
export class RecordsImportDialog {
  readonly data = inject<RecordsImportDialogData>(MAT_DIALOG_DATA);

  refused(): boolean {
    return (this.data.report.rejected ?? 0) > 0;
  }
}
