import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { RUNTIME_CONFIGURATION, serviceRootOf } from '@processpuzzle/util';
import { Observable, Subject } from 'rxjs';
import { ENTITY_SERVICE_ROOT_KEY } from '../base-entity-definition/entity-definition.service';

/** `add` leaves a record whose natural key is stored as it is; `upsert` updates it to the file's values. */
export type RecordsImportMode = 'add' | 'upsert';

/** What happened to one record of a file — the contract's `RecordsImportItem.action`. */
export type RecordsImportAction = 'created' | 'updated' | 'already-present' | 'kept' | 'rejected';

export interface RecordsImportItem {
  index: number;
  entityDefinitionCode: string;
  action: RecordsImportAction;
  id?: string;
  detail?: string;
}

/** The contract's `RecordsImportReport`: the counts and one item per record of the file. */
export interface RecordsImportReport {
  dryRun: boolean;
  mode: RecordsImportMode;
  created?: number;
  updated?: number;
  alreadyPresent?: number;
  rejected?: number;
  items: RecordsImportItem[];
}

/**
 * The records of an organization as a file — `GET /organizations/{orgKey}/records/export` and
 * `POST /organizations/{orgKey}/records/import`, which need administration rights (a member without them is answered 403; the
 * HTTP interceptor reports it).
 *
 * The file is the default-entities YAML the backend writes, so one type's export loads into another organization unchanged.
 */
@Injectable({ providedIn: 'root' })
export class BaseEntityRecordsService {
  private readonly httpClient = inject(HttpClient);
  private readonly runtimeConfiguration = inject(RUNTIME_CONFIGURATION, { optional: true });
  private readonly importedSubject = new Subject<string>();

  /**
   * Emits the entity definition code of a type whose records an import has kept. The toolbar that imports and the list that
   * shows the type are not parent and child, so this is how the list learns to reload.
   */
  readonly imported$: Observable<string> = this.importedSubject.asObservable();

  notifyImported(entityDefinitionCode: string): void {
    this.importedSubject.next(entityDefinitionCode);
  }

  /** The records of one entity type, as the YAML file the backend writes for it. */
  exportRecords(entityDefinitionCode: string): Observable<Blob> {
    const root = serviceRootOf(this.runtimeConfiguration, ENTITY_SERVICE_ROOT_KEY);
    return this.httpClient.get(`${root}/records/export`, {
      params: { entities: entityDefinitionCode },
      responseType: 'blob',
    });
  }

  /**
   * Loads a records file. With `dryRun` the same load is rolled back and the report says what would happen; a refused record
   * makes the whole load fail, so a dry run is how the user sees the refusals before anything is kept.
   */
  importRecords(file: File, options: { mode: RecordsImportMode; dryRun: boolean }): Observable<RecordsImportReport> {
    const root = serviceRootOf(this.runtimeConfiguration, ENTITY_SERVICE_ROOT_KEY);
    const body = new FormData();
    body.append('file', file, file.name);
    return this.httpClient.post<RecordsImportReport>(`${root}/records/import`, body, {
      params: { mode: options.mode, dryRun: String(options.dryRun) },
    });
  }
}
