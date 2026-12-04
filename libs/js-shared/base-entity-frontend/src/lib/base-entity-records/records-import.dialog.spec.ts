import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { RecordsImportDialog, RecordsImportDialogData } from './records-import.dialog';

function render(data: RecordsImportDialogData) {
  TestBed.configureTestingModule({
    imports: [RecordsImportDialog],
    providers: [
      provideTranslocoTesting({ translations: {} }),
      { provide: MAT_DIALOG_DATA, useValue: data },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
    ],
  });
  const fixture = TestBed.createComponent(RecordsImportDialog);
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('RecordsImportDialog', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('shows what the import would do, count by count', () => {
    const element = render({
      fileName: 'countries.yaml',
      report: { dryRun: true, mode: 'add', created: 249, updated: 0, alreadyPresent: 3, rejected: 0, items: [] },
    });

    const counts = element.querySelector('[data-testid="records-import-counts"]')?.textContent ?? '';
    expect(counts).toContain('249');
    expect(counts).toContain('3');
  });

  it('offers the import when every record is accepted', () => {
    const element = render({ fileName: 'countries.yaml', report: { dryRun: true, mode: 'add', rejected: 0, items: [] } });

    expect(element.querySelector('[data-testid="records-import-refused"]')).toBeNull();
    expect((element.querySelector('[data-testid="records-import-confirm"]') as HTMLButtonElement).disabled).toBe(false);
  });

  it('refuses the import, and says so, when a record is refused', () => {
    const element = render({ fileName: 'countries.yaml', report: { dryRun: true, mode: 'add', rejected: 2, items: [] } });

    expect(element.querySelector('[data-testid="records-import-refused"]')).not.toBeNull();
    expect((element.querySelector('[data-testid="records-import-confirm"]') as HTMLButtonElement).disabled).toBe(true);
  });
});
