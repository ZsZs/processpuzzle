import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatProgressBar } from '@angular/material/progress-bar';
import { TranslocoPipe } from '@jsverse/transloco';
import { STARTER_EXCHANGE_I18N_SCOPE } from '../base-starter.i18n';
import { DefinitionExchangeStore, ORGANIZATION_SCOPE } from '../domain/definition-exchange.store';
import { DraftImportItem, InstalledStarter } from '../domain/starter';
import { SAVE_FILE } from './saved-file';

/**
 * Takes definitions out of the organization and puts them back, for the people who author a starter with the designers
 * (design §12): export the whole organization or one installed domain starter as the file a starter is made of, and import
 * such a file into the draft.
 *
 * **Export** shows first what the file would hold and what it leaves out (definitions that were never released, files
 * carried unchanged from the installed version) and downloads on confirmation. **Import** previews first: what is added,
 * replaced, left alone and removed as a draft, the unreleased work that stands in the way, and the problems the next
 * release would find; then imports on confirmation. An import writes drafts only. Both need administration rights, which
 * the server checks.
 */
@Component({
  selector: 'pp-definition-exchange',
  standalone: true,
  imports: [TranslocoPipe, MatButton, MatProgressBar],
  providers: [DefinitionExchangeStore],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="exchange" data-testid="definition-exchange">
      <h3 class="exchange__title">{{ scope + '.title' | transloco }}</h3>
      <p class="exchange__hint">{{ scope + '.hint' | transloco }}</p>

      <h4 class="exchange__subtitle">{{ scope + '.export.title' | transloco }}</h4>
      <div class="exchange__actions">
        <label>
          {{ scope + '.export.scope' | transloco }}
          <select data-testid="exchange-scope" (change)="pickScope($event)">
            <option [value]="organizationScope" [selected]="store.scope() === organizationScope">{{ scope + '.export.organization' | transloco }}</option>
            @for (starter of domainStarters(); track starter.starterId) {
              <option [value]="'starter:' + starter.starterId" [selected]="store.scope() === 'starter:' + starter.starterId">
                {{ starter.starterId }} {{ starter.version }}
              </option>
            }
          </select>
        </label>
        @if (store.scope() !== organizationScope) {
          <label>
            {{ scope + '.export.version' | transloco }}
            <input data-testid="exchange-version" type="text" [value]="store.version()" (input)="setVersion($event)" />
          </label>
        }
        <button mat-stroked-button type="button" data-testid="exchange-show" [disabled]="!store.canExport()" (click)="store.loadExportReport()">
          {{ scope + '.export.show' | transloco }}
        </button>
        <button mat-flat-button type="button" data-testid="exchange-download" [disabled]="!store.exportReport() || !store.canExport()" (click)="download()">
          {{ scope + '.export.download' | transloco }}
        </button>
      </div>

      @if (store.exportReport(); as report) {
        <div class="exchange__report" data-testid="export-report">
          <strong>{{ report.id }} {{ report.version }}</strong>
          <span>{{ scope + '.export.files' | transloco: { count: report.files.length } }}</span>
          @if (report.warnings.length) {
            <ul class="exchange__warnings" data-testid="export-warnings">
              @for (warning of report.warnings; track $index) {
                <li>{{ warning }}</li>
              }
            </ul>
          }
          @if (report.notReleased.length) {
            <p>{{ scope + '.export.notReleased' | transloco }}</p>
            <ul data-testid="export-not-released">
              @for (left of report.notReleased; track left.kind + ':' + left.key) {
                <li>{{ left.kind }} <code>{{ left.key }}</code></li>
              }
            </ul>
          }
          <table class="exchange__files" data-testid="export-files">
            <tbody>
              @for (file of report.files; track file.path) {
                <tr>
                  <td>
                    <code>{{ file.path }}</code>
                  </td>
                  <td>{{ file.kind }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }

      <h4 class="exchange__subtitle">{{ scope + '.import.title' | transloco }}</h4>
      <div class="exchange__actions">
        <input data-testid="exchange-file" type="file" accept=".zip,application/zip" (change)="chooseFile($event)" />
        <label class="exchange__discard">
          <input data-testid="exchange-discard" type="checkbox" [checked]="store.discardDrafts()" (change)="setDiscard($event)" />
          {{ scope + '.import.discard' | transloco }}
        </label>
        <button mat-stroked-button type="button" data-testid="exchange-preview" [disabled]="!store.canPreviewImport()" (click)="store.previewImport()">
          {{ scope + '.import.preview' | transloco }}
        </button>
        <button mat-flat-button type="button" data-testid="exchange-apply" [disabled]="!store.canApplyImport()" (click)="store.applyImport()">
          {{ scope + '.import.apply' | transloco }}
        </button>
      </div>

      @if (store.isBusy()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (store.error(); as error) {
        <p class="exchange__error" data-testid="exchange-error">{{ error }}</p>
      }

      @if (store.importReport(); as r) {
        <div class="exchange__report" [class]="'exchange__report exchange__report--' + r.status" data-testid="draft-import-report">
          <strong data-testid="draft-import-status">{{ scope + '.import.status.' + r.status | transloco }}</strong>
          @if (r.scope) {
            <span>{{ r.scope }}</span>
          }
          @if (r.status !== 'rejected') {
            <span data-testid="draft-import-summary">
              {{ scope + '.import.summary' | transloco: { add: count('add'), replace: count('replace'), unchanged: count('unchanged'), remove: count('remove') } }}
            </span>
            <p>{{ scope + '.import.drafts' | transloco }}</p>
          }
          @if (r.errors?.length) {
            <ul class="exchange__errors" data-testid="draft-import-errors">
              @for (error of r.errors; track $index) {
                <li>
                  @if (error.file) {
                    <code>{{ error.file }}</code>:
                  }
                  {{ error.message }}
                </li>
              }
            </ul>
          }
          @if (r.pendingDrafts?.length) {
            <p>{{ scope + '.import.pending' | transloco }}</p>
            <ul data-testid="draft-import-pending">
              @for (pending of r.pendingDrafts; track pending.kind + ':' + pending.key) {
                <li>{{ pending.kind }} <code>{{ pending.key }}</code> ({{ pending.change }})</li>
              }
            </ul>
          }
          @if (r.releaseProblems?.length) {
            <p>{{ scope + '.import.problems' | transloco }}</p>
            <ul data-testid="draft-import-problems">
              @for (problem of r.releaseProblems; track $index) {
                <li [class]="'exchange__problem--' + problem.severity">
                  @if (problem.kind) {
                    {{ problem.kind }} <code>{{ problem.key }}</code>:
                  }
                  {{ problem.message }}
                </li>
              }
            </ul>
          }
          @if (r.migrationSteps) {
            <p data-testid="draft-import-steps">{{ scope + '.import.steps' | transloco: { count: r.migrationSteps } }}</p>
          }
          @if (r.warnings?.length) {
            <ul class="exchange__warnings" data-testid="draft-import-warnings">
              @for (warning of r.warnings; track $index) {
                <li>{{ warning }}</li>
              }
            </ul>
          }
          @if (r.items?.length) {
            <table class="exchange__files" data-testid="draft-import-items">
              <tbody>
                @for (item of r.items; track item.kind + ':' + item.key) {
                  <tr [attr.data-testid]="'draft-item-' + item.kind + '-' + item.key">
                    <td>{{ item.kind }}</td>
                    <td>
                      <code>{{ item.key }}</code>
                    </td>
                    <td>{{ scope + '.import.action.' + item.action | transloco }}</td>
                    <td>{{ item.note ?? '' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          }
        </div>
      }
    </section>
  `,
  styles: `
    .exchange {
      display: flex;
      flex-direction: column;
      gap: 10px;
      margin-top: 16px;
    }
    .exchange__title,
    .exchange__subtitle {
      margin: 0;
      font-size: 15px;
    }
    .exchange__subtitle {
      font-size: 14px;
      margin-top: 6px;
    }
    .exchange__hint {
      margin: 0;
      color: #666666;
    }
    .exchange__actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 12px;
    }
    .exchange__report {
      display: flex;
      flex-direction: column;
      gap: 6px;
      padding: 8px 12px;
      border-left: 4px solid #1976d2;
      background-color: #f3f8fd;
      font-size: 13px;
    }
    .exchange__report--rejected {
      border-left-color: #c62828;
      background-color: #fdf3f3;
    }
    .exchange__files {
      border-collapse: collapse;
    }
    .exchange__files td {
      padding: 2px 16px 2px 0;
      border-bottom: 1px solid #eeeeee;
    }
    .exchange__warnings {
      color: #ef6c00;
    }
    .exchange__error,
    .exchange__errors,
    .exchange__problem--error {
      color: #c62828;
    }
    .exchange__problem--warning {
      color: #ef6c00;
    }
  `,
})
export class DefinitionExchangeComponent {
  protected readonly store = inject(DefinitionExchangeStore);
  protected readonly scope = STARTER_EXCHANGE_I18N_SCOPE;
  protected readonly organizationScope = ORGANIZATION_SCOPE;
  private readonly save = inject(SAVE_FILE);

  /** The starters installed in the organization; only the domain ones have a scope of their own to export. */
  readonly starters = input<readonly InstalledStarter[]>([]);
  protected readonly domainStarters = computed(() => this.starters().filter((starter) => starter.domainStarter));

  protected pickScope(event: Event): void {
    this.store.selectScope((event.target as HTMLSelectElement).value);
  }

  protected setVersion(event: Event): void {
    this.store.setVersion((event.target as HTMLInputElement).value);
  }

  protected async download(): Promise<void> {
    const file = await this.store.download();
    if (file) this.save(file.blob, file.fileName);
  }

  protected chooseFile(event: Event): void {
    this.store.chooseFile((event.target as HTMLInputElement).files?.item(0) ?? undefined);
  }

  protected setDiscard(event: Event): void {
    this.store.setDiscardDrafts((event.target as HTMLInputElement).checked);
  }

  protected count(action: string): number {
    return this.store.importReport()?.items?.filter((item: DraftImportItem) => item.action === action).length ?? 0;
  }
}
