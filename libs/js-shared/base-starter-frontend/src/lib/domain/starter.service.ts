import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { RUNTIME_CONFIGURATION, serviceRootOf } from '@processpuzzle/util';
import { catchError, map, Observable, of, throwError } from 'rxjs';
import {
  CatalogStarter,
  DraftImportReport,
  ExportReport,
  ImportReport,
  InstalledStarter,
  isDraftImportReport,
  isImportReport,
  isUpgradeReport,
  StarterSelection,
  UpgradeReport,
} from './starter';

/**
 * The tenant-free root the catalog lives under: the organization-scoped root with its
 * `/organizations/<orgKey>` tail removed, since a starter belongs to no organization.
 */
export function catalogRootOf(organizationRoot: string): string {
  return organizationRoot.replace(/\/organizations\/[^/]+\/?$/, '');
}

function exportParams(scope: string, version?: string): Record<string, string> {
  return version ? { scope, version } : { scope };
}

/** The file name a `Content-Disposition: attachment; filename="x.zip"` header carries, or a generic one. */
export function fileNameOf(header: string | null): string {
  const match = header ? /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(header) : null;
  return match ? decodeURIComponent(match[1]) : 'export.zip';
}

/**
 * base-starter-backend's endpoints. The organization-scoped ones live under `STARTER_SERVICE_ROOT` (falling
 * back to `BACKEND_SERVICE_ROOT`, like every feature root); the catalog under the same root without its
 * organization segment.
 */
@Injectable({ providedIn: 'root' })
export class StarterService {
  private readonly http = inject(HttpClient);
  private readonly root = serviceRootOf(inject(RUNTIME_CONFIGURATION), 'STARTER_SERVICE_ROOT');
  private readonly catalogRoot = catalogRootOf(this.root);

  listCatalog(): Observable<CatalogStarter[]> {
    return this.http.get<CatalogStarter[]>(`${this.catalogRoot}/starters`);
  }

  /**
   * Installs a catalog starter, as a dry run or for real. The backend fetches the bundle itself.
   *
   * A refused install is not an error here: the server answers 409 (the organization holds instance data),
   * 413 or 422 with the same `ImportReport` a successful one returns, status `rejected` and the reasons in
   * `errors`, and that report is what this emits. Only a failure that carries no report — a 403, a 404, a
   * 503, no network — errors.
   */
  install(selection: StarterSelection, dryRun: boolean): Observable<ImportReport> {
    return this.http.post<ImportReport>(`${this.root}/starters/install`, { ...selection, dryRun }).pipe(
      catchError((error: unknown) => (error instanceof HttpErrorResponse && isImportReport(error.error) ? of(error.error) : throwError(() => error))),
    );
  }

  /**
   * Upgrades an installed starter to `version` — or, left out, to the next version on offer — as a dry run or for real.
   * The upgrade writes drafts; nothing is released. Like {@link install}, a refused upgrade (422) is the report it carries,
   * not an error.
   */
  upgrade(starterId: string, dryRun: boolean, version?: string): Observable<UpgradeReport> {
    const body = version ? { version, dryRun } : { dryRun };
    return this.http.post<UpgradeReport>(`${this.root}/starters/${encodeURIComponent(starterId)}/upgrade`, body).pipe(
      catchError((error: unknown) => (error instanceof HttpErrorResponse && isUpgradeReport(error.error) ? of(error.error) : throwError(() => error))),
    );
  }

  /**
   * Removes an installed domain starter — the definitions it brought, and its mounts — as a dry run or for real. The
   * definitions go as drafts, as with a designer's delete: the released ones follow with the organization's next release.
   *
   * Like {@link install}, a refusal is the report it carries, not an error: 409 while the starter's own entity types or
   * workflows hold data, or something still needs one of its definitions; 422 for a starter that replaced the
   * organization's definitions, or a common.
   */
  uninstall(starterId: string, dryRun: boolean): Observable<ImportReport> {
    return this.http
      .delete<ImportReport>(`${this.root}/starters/${encodeURIComponent(starterId)}`, { params: { dryRun: String(dryRun) } })
      .pipe(catchError((error: unknown) => (error instanceof HttpErrorResponse && isImportReport(error.error) ? of(error.error) : throwError(() => error))));
  }


  /** What an export of `scope` (`organization` or `starter:<id>`) would hold and leave out, without the file. */
  exportReport(scope: string, version?: string): Observable<ExportReport> {
    return this.http.get<ExportReport>(`${this.root}/export/report`, { params: exportParams(scope, version) });
  }

  /** The export file itself, with the name the server suggests. */
  downloadExport(scope: string, version?: string): Observable<{ readonly blob: Blob; readonly fileName: string }> {
    return this.http
      .get(`${this.root}/export`, { params: exportParams(scope, version), responseType: 'blob', observe: 'response' })
      .pipe(map((response) => ({ blob: response.body as Blob, fileName: fileNameOf(response.headers.get('Content-Disposition')) })));
  }

  /**
   * Imports an export file into the draft, as a dry run or for real. Nothing goes live. A refused import is not an error
   * here: unreleased work in the scope (409), a file over a limit (413) or an invalid one (422) answers the same report,
   * status `rejected`, and that report is what this emits.
   */
  importDefinitions(file: File, dryRun: boolean, discardDrafts: boolean): Observable<DraftImportReport> {
    const form = new FormData();
    form.append('bundle', file, file.name);
    return this.http
      .post<DraftImportReport>(`${this.root}/import`, form, { params: { dryRun: String(dryRun), discardDrafts: String(discardDrafts) } })
      .pipe(catchError((error: unknown) => (error instanceof HttpErrorResponse && isDraftImportReport(error.error) ? of(error.error) : throwError(() => error))));
  }

  listInstalled(): Observable<InstalledStarter[]> {
    return this.http.get<InstalledStarter[]>(`${this.root}/starters`);
  }
}
