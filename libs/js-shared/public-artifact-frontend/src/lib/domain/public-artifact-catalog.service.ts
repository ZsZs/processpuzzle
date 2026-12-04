import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { catchError, map, Observable, of, throwError } from 'rxjs';
import { EMPTY_PUBLIC_ARTIFACT_CATALOG, parsePublicArtifactCatalog, PUBLIC_ARTIFACT_CATALOG_PATH, PublicArtifactCatalog } from './public-artifact';

@Injectable({ providedIn: 'root' })
export class PublicArtifactCatalogService {
  private readonly http = inject(HttpClient);

  loadCatalog(): Observable<PublicArtifactCatalog> {
    return this.http.get<unknown>(PUBLIC_ARTIFACT_CATALOG_PATH).pipe(
      map(parsePublicArtifactCatalog),
      catchError((error: unknown) =>
        error instanceof HttpErrorResponse && error.status === 404 ? of(EMPTY_PUBLIC_ARTIFACT_CATALOG) : throwError(() => error),
      ),
    );
  }
}