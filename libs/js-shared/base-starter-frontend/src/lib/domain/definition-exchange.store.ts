import { computed, inject } from '@angular/core';
import { withDevtools } from '@angular-architects/ngrx-toolkit';
import { patchState, signalStore, withComputed, withMethods, withState } from '@ngrx/signals';
import { httpErrorMessage } from '@processpuzzle/util';
import { firstValueFrom } from 'rxjs';
import { DraftImportReport, ExportReport } from './starter';
import { StarterService } from './starter.service';

/** The scope of an export that is the whole organization; a starter's is `starter:<id>`. */
export const ORGANIZATION_SCOPE = 'organization';

type DefinitionExchangeState = {
  /** What to export: `organization`, or `starter:<id>` of an installed domain starter. */
  scope: string;
  /** The version a starter's export proposes; empty for the default (the installed one, patch raised). */
  version: string;
  /** What the export of {@link DefinitionExchangeState.scope} would hold and leave out. Picking another scope discards it. */
  exportReport: ExportReport | undefined;
  /** The file the user picked to import. Picking another one discards every report about the previous one. */
  importFile: File | undefined;
  /** Whether unreleased work inside the file's scope may be thrown away, instead of refusing the import. */
  discardDrafts: boolean;
  /** The dry run of the import of {@link DefinitionExchangeState.importFile}. */
  importPreview: DraftImportReport | undefined;
  /** The applied import. */
  importApplied: DraftImportReport | undefined;
  isBusy: boolean;
  /** A failure that carried no report — no network, 403, 503. A refused import is a report, not this. */
  error: string | undefined;
};

const initialState: DefinitionExchangeState = {
  scope: ORGANIZATION_SCOPE,
  version: '',
  exportReport: undefined,
  importFile: undefined,
  discardDrafts: false,
  importPreview: undefined,
  importApplied: undefined,
  isBusy: false,
  error: undefined,
};

/**
 * The state of exporting and importing definitions: show what an export would hold, then download it; pick a file, preview
 * what importing it into the draft would do, then import it.
 *
 * **Import only what was previewed.** Importing is enabled only once a dry run of the *current* file, with the *current*
 * discard choice, came back `would-apply`; changing either clears the preview. The import writes drafts only: nothing is
 * released until the organization's next release.
 */
export const DefinitionExchangeStore = signalStore(
  withState(initialState),
  withComputed((store) => ({
    /** The import report to show: the applied one once there is one, the preview before. */
    importReport: computed(() => store.importApplied() ?? store.importPreview()),
    canExport: computed(() => !store.isBusy()),
    canPreviewImport: computed(() => !!store.importFile() && !store.isBusy()),
    canApplyImport: computed(() => !!store.importFile() && !store.isBusy() && !store.importApplied() && store.importPreview()?.status === 'would-apply'),
  })),
  withMethods((store, service = inject(StarterService)) => {
    async function runImport(dryRun: boolean): Promise<void> {
      const file = store.importFile();
      if (!file) return;
      patchState(store, { isBusy: true, error: undefined });
      try {
        const report = await firstValueFrom(service.importDefinitions(file, dryRun, store.discardDrafts()));
        patchState(store, dryRun ? { importPreview: report } : { importApplied: report });
      } catch (error: unknown) {
        patchState(store, { error: httpErrorMessage(error) });
      } finally {
        patchState(store, { isBusy: false });
      }
    }

    return {
      /** Picks what to export, and drops the report of the previous pick. */
      selectScope(scope: string): void {
        patchState(store, { scope, version: '', exportReport: undefined, error: undefined });
      },
      setVersion(version: string): void {
        patchState(store, { version, exportReport: undefined });
      },
      /** Asks what the export would hold and leave out, writing nothing. */
      async loadExportReport(): Promise<void> {
        patchState(store, { isBusy: true, error: undefined, exportReport: undefined });
        try {
          const version = store.version().trim() || undefined;
          patchState(store, { exportReport: await firstValueFrom(service.exportReport(store.scope(), version)) });
        } catch (error: unknown) {
          patchState(store, { error: httpErrorMessage(error) });
        } finally {
          patchState(store, { isBusy: false });
        }
      },
      /** The export file, or undefined when it could not be made (the error is in the state). */
      async download(): Promise<{ readonly blob: Blob; readonly fileName: string } | undefined> {
        patchState(store, { isBusy: true, error: undefined });
        try {
          const version = store.version().trim() || undefined;
          return await firstValueFrom(service.downloadExport(store.scope(), version));
        } catch (error: unknown) {
          patchState(store, { error: httpErrorMessage(error) });
          return undefined;
        } finally {
          patchState(store, { isBusy: false });
        }
      },
      chooseFile(file: File | undefined): void {
        patchState(store, { importFile: file, importPreview: undefined, importApplied: undefined, error: undefined });
      },
      setDiscardDrafts(discardDrafts: boolean): void {
        patchState(store, { discardDrafts, importPreview: undefined, importApplied: undefined });
      },
      previewImport: () => runImport(true),
      applyImport: () => runImport(false),
    };
  }),
  withDevtools('DefinitionExchange'),
);
