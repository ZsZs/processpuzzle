import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { DraftImportReport, ExportReport, InstalledStarter } from '../domain/starter';
import { StarterService } from '../domain/starter.service';
import { DefinitionExchangeComponent } from './definition-exchange.component';
import { SAVE_FILE } from './saved-file';


const translations = {
  en: {
    'base_starter.exchange.export.organization': 'The whole organization',
    'base_starter.exchange.import.status.would-apply': 'Would import as drafts',
    'base_starter.exchange.import.status.rejected': 'Refused',
    'base_starter.exchange.import.status.applied': 'Imported as drafts',
    'base_starter.exchange.import.summary': '{{add}} to add, {{replace}} to replace, {{unchanged}} unchanged, {{remove}} to remove',
    'base_starter.exchange.import.action.replace': 'replace',
    'base_starter.exchange.import.action.keep-in-use': 'kept (in use)',
    'base_starter.exchange.import.steps': '{{count}} steps',
  },
};

const installed: InstalledStarter[] = [
  { starterId: 'inv', version: '0.1.3', installedAt: '2026-11-01T10:00:00Z', domainStarter: true },
  { starterId: 'old', version: '1.0.0', installedAt: '2026-11-01T10:00:00Z', domainStarter: false },
];
const exportReport: ExportReport = {
  scope: 'starter:inv',
  id: 'inv',
  version: '0.1.4',
  files: [{ path: 'entities/inv-item.yaml', kind: 'entity' }],
  notReleased: [{ kind: 'entity', key: 'inv-new' }],
  carried: [],
  warnings: ['heads up'],
};
const preview: DraftImportReport = {
  dryRun: true,
  status: 'would-apply',
  scope: 'organization',
  items: [
    { kind: 'entity', key: 'boat', action: 'replace' },
    { kind: 'rule', key: 'r1', action: 'keep-in-use', note: 'a module uses it' },
  ],
  releaseProblems: [{ severity: 'error', kind: 'module', key: 'm', message: 'shows a lost attribute' }],
  migrationSteps: 2,
};
const refused: DraftImportReport = {
  dryRun: true,
  status: 'rejected',
  errors: [{ message: 'The scope holds unreleased work' }],
  pendingDrafts: [{ kind: 'entity', key: 'boat', change: 'changed' }],
};

describe('DefinitionExchangeComponent', () => {
  let fixture: ComponentFixture<DefinitionExchangeComponent>;
  let service: { exportReport: ReturnType<typeof vi.fn>; downloadExport: ReturnType<typeof vi.fn>; importDefinitions: ReturnType<typeof vi.fn> };
  let save: ReturnType<typeof vi.fn>;

  const host = (): HTMLElement => fixture.nativeElement as HTMLElement;
  const byTestId = (id: string) => host().querySelector<HTMLElement>(`[data-testid="${id}"]`);

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  async function click(id: string): Promise<void> {
    byTestId(id)?.click();
    await settle();
  }

  async function chooseFile(): Promise<void> {
    const input = byTestId('exchange-file') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: { item: () => new File(['zip'], 'export.zip') }, configurable: true });
    input.dispatchEvent(new Event('change'));
    await settle();
  }

  beforeEach(async () => {
    service = { exportReport: vi.fn(), downloadExport: vi.fn(), importDefinitions: vi.fn() };
    save = vi.fn();
    await TestBed.configureTestingModule({
      imports: [DefinitionExchangeComponent],
      providers: [provideTranslocoTesting({ translations }), { provide: StarterService, useValue: service }, { provide: SAVE_FILE, useValue: save }],
    }).compileComponents();
    fixture = TestBed.createComponent(DefinitionExchangeComponent);
    fixture.componentRef.setInput('starters', installed);
    await settle();
  });

  it('offers the organization and the domain starters only, and a version only for a starter', async () => {
    const options = Array.from(host().querySelectorAll('[data-testid="exchange-scope"] option')).map((option) => option.textContent?.trim());
    expect(options).toEqual(['The whole organization', 'inv 0.1.3']);
    expect(byTestId('exchange-version')).toBeNull();

    const select = byTestId('exchange-scope') as HTMLSelectElement;
    select.value = 'starter:inv';
    select.dispatchEvent(new Event('change'));
    await settle();

    expect(byTestId('exchange-version')).not.toBeNull();
  });

  it('shows what the export holds and leaves out before it downloads, and saves the file on confirmation', async () => {
    expect((byTestId('exchange-download') as HTMLButtonElement).disabled).toBe(true);
    service.exportReport.mockReturnValueOnce(of(exportReport));

    await click('exchange-show');

    expect(byTestId('export-files')?.textContent).toContain('entities/inv-item.yaml');
    expect(byTestId('export-not-released')?.textContent).toContain('inv-new');
    expect(byTestId('export-warnings')?.textContent).toContain('heads up');
    const blob = new Blob(['zip']);
    service.downloadExport.mockReturnValueOnce(of({ blob, fileName: 'inv-0.1.4.zip' }));

    await click('exchange-download');

    expect(save).toHaveBeenCalledWith(blob, 'inv-0.1.4.zip');
  });

  it('previews an import, shows what it would do and the release problems, and imports only after that', async () => {
    expect((byTestId('exchange-preview') as HTMLButtonElement).disabled).toBe(true);
    await chooseFile();
    expect((byTestId('exchange-apply') as HTMLButtonElement).disabled).toBe(true);
    service.importDefinitions.mockReturnValueOnce(of(preview));

    await click('exchange-preview');

    expect(service.importDefinitions).toHaveBeenCalledWith(expect.any(File), true, false);
    expect(byTestId('draft-import-status')?.textContent).toContain('Would import as drafts');
    expect(byTestId('draft-import-summary')?.textContent).toContain('1 to replace');
    expect(byTestId('draft-item-rule-r1')?.textContent).toContain('a module uses it');
    expect(byTestId('draft-import-problems')?.textContent).toContain('shows a lost attribute');
    expect(byTestId('draft-import-steps')?.textContent).toContain('2 steps');
    expect((byTestId('exchange-apply') as HTMLButtonElement).disabled).toBe(false);
    service.importDefinitions.mockReturnValueOnce(of({ ...preview, dryRun: false, status: 'applied' }));

    await click('exchange-apply');

    expect(service.importDefinitions).toHaveBeenLastCalledWith(expect.any(File), false, false);
    expect(byTestId('draft-import-status')?.textContent).toContain('Imported as drafts');
  });

  it('lists the unreleased work that refused the import, offers discarding, and cannot import', async () => {
    await chooseFile();
    service.importDefinitions.mockReturnValueOnce(of(refused));

    await click('exchange-preview');

    expect(byTestId('draft-import-status')?.textContent).toContain('Refused');
    expect(byTestId('draft-import-errors')?.textContent).toContain('unreleased work');
    expect(byTestId('draft-import-pending')?.textContent).toContain('boat');
    expect((byTestId('exchange-apply') as HTMLButtonElement).disabled).toBe(true);

    const discard = byTestId('exchange-discard') as HTMLInputElement;
    discard.checked = true;
    discard.dispatchEvent(new Event('change'));
    service.importDefinitions.mockReturnValueOnce(of(preview));
    await click('exchange-preview');

    expect(service.importDefinitions).toHaveBeenLastCalledWith(expect.any(File), true, true);
  });
});
