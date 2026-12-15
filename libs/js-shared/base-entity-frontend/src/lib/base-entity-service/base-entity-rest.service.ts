import { assertPersistedEntity, BaseEntity, PersistedEntity } from '../base-entity/base-entity';
import { map, Observable } from 'rxjs';
import { inject, Inject } from '@angular/core';
import { BaseEntityMapper } from '../base-entity.mapper';
import { HttpClient, HttpContext, HttpHeaders } from '@angular/common/http';
import { BaseEntityLoadResponse, BaseEntityQueryCondition, OrderBy } from './base-entity-load-response';
import { buildUrl } from 'build-url-ts';
import { EXPECTED_ERROR_STATUSES, RUNTIME_CONFIGURATION, serviceRootOf } from '@processpuzzle/util';
import { BaseEntityService } from './base-entity.service';
import { toRsql } from './rsql';

export class BaseEntityRestService<Entity extends BaseEntity> implements BaseEntityService<Entity> {
  private readonly runtimeConfiguration = inject(RUNTIME_CONFIGURATION);
  protected baseUrl: string;
  protected httpClient = inject(HttpClient);
  protected headers = new HttpHeaders({
    'Content-Type': 'application/json; charset=utf-8',
    'Access-Control-Allow-Methods': 'GET, HEAD, PUT, PATCH, POST, DELETE',
    'Access-Control-Allow-Origin-Credentials': 'true',
    'Access-Control-Allow-Headers': 'Origin, Accept, X-Requested-With, Content-Type, Access-Control-Request-Method, Access-Control-Request-Headers',
  });

  /**
   * Names of the two query parameters a filtered, sorted collection read is built from. Overridable
   * because the workspace's contracts do not agree on them: `shared-api.yaml` and every feature that
   * refers to it say `where` / `order`, while base-entity's *instances* resource says `rsql` / `sort`
   * (`base-entity-api.yaml`, `listEntities`). The RSQL and the sort expression themselves are identical,
   * so a subclass renames rather than reimplements — see `DynamicEntityService`.
   */
  protected readonly filterParamName: string = 'where';
  protected readonly sortParamName: string = 'order';

  constructor(
    @Inject('entityMapper') protected entityMapper: BaseEntityMapper<Entity>,
    protected urlProperty: string,
    protected resourceUrl: string,
  ) {
    // Through the shared helper rather than a bare read, so the fallback `BaseConfiguration` documents for
    // the optional per-feature roots — absent, use `BACKEND_SERVICE_ROOT` — holds for entity endpoints too
    // and not only for the translations resource. No deployment leaves `BACKEND_SERVICE_ROOT` out, so a
    // service naming an optional root of its own resolves the same way it always did.
    this.baseUrl = serviceRootOf(this.runtimeConfiguration, urlProperty);
  }

  // region public accessor and mutator methods
  delete(id: string): Observable<unknown> {
    const pathParams = new Map<string, string>([['id', String(id)]]);
    const fullUrl = this.buildFullUrl(this.resourceUrl + '/%{id}', { pathParams });
    if (fullUrl) {
      return this.httpClient.delete(fullUrl, { headers: this.headers });
    } else throw new Error('Could not determine the full url');
  }

  deleteAll(): Observable<unknown> {
    return this.httpClient.delete(this.resourceUrl, { headers: this.headers });
  }

  findAll(page?: number): Observable<BaseEntityLoadResponse<PersistedEntity<Entity>> | PersistedEntity<Entity>[] | PersistedEntity<Entity>> {
    return this.findByQuery({ page });
  }

  findByQuery(queryCondition: BaseEntityQueryCondition): Observable<BaseEntityLoadResponse<PersistedEntity<Entity>> | PersistedEntity<Entity>[] | PersistedEntity<Entity>> {
    const fullUrl = this.buildFullUrl(this.resourceUrl, queryCondition);
    if (fullUrl) {
      return this.httpClient.get(fullUrl, { headers: this.headers, observe: 'response', context: this.readContext() }).pipe(
        map((httpResponse) => {
          if (httpResponse.status === 204 || this.isEmptyBody(httpResponse.body)) {
            throw new Error('The query returned no content.');
          }
          return this.isPagedResponse(httpResponse.body) ? this.mapPagedResponse(httpResponse.body) : this.mapSimpleResponse(httpResponse.body);
        }),
      );
    } else throw new Error('Could not determine the full url');
  }

  private isPagedResponse(body: unknown): boolean {
    return body !== null && typeof body === 'object' && !Array.isArray(body) && Array.isArray((body as { content?: unknown }).content);
  }

  private isEmptyBody(body: unknown): boolean {
    if (body == null) return true;
    if (Array.isArray(body)) return body.length === 0;
    if (typeof body === 'object') return Object.keys(body as object).length === 0;
    if (typeof body === 'string') return body.length === 0;
    return false;
  }

  /**
   * Reads one entity by id. The `/%{id}` suffix is what makes this a single-entity read: without it the
   * URL is the collection's, and the response mapper then sees a list where it expects one record — the
   * embedded implementation of this interface addresses one document, and so does this one.
   */
  findById(id: string, expectedErrorStatuses: readonly number[] = []): Observable<void | PersistedEntity<Entity>> {
    const queryCondition: BaseEntityQueryCondition = { pathParams: new Map<string, string>([['id', String(id)]]) };
    const fullUrl = this.buildFullUrl(this.resourceUrl + '/%{id}', queryCondition);
    if (fullUrl) {
      return this.httpClient.get(fullUrl, { headers: this.headers, context: this.contextWithExpectedErrors(expectedErrorStatuses) }).pipe(
        map((httpResponse: unknown) => {
          return this.mapEntityResponse(httpResponse);
        }),
      );
    } else throw new Error('Could not determine the full url');
  }

  add(entity: Entity, id?: number): Observable<PersistedEntity<Entity>> {
    const dto = this.entityMapper.toDto(entity);
    const fullUrl = this.buildFullUrl(this.resourceUrl, {});
    if (fullUrl) {
      return this.httpClient.post(fullUrl, dto, { headers: this.headers }).pipe(
        map((response: unknown) => {
          return this.mapEntityResponse(response, id);
        }),
      );
    } else throw new Error('Could not determine the full url');
  }

  update(entity: PersistedEntity<Entity>): Observable<PersistedEntity<Entity>> {
    const dto = this.entityMapper.toDto(entity);
    const pathParams = new Map<string, string>([['id', String(entity.id)]]);
    const fullUrl = this.buildFullUrl(this.resourceUrl + '/%{id}', { pathParams });
    if (fullUrl) {
      return this.httpClient.put(fullUrl, dto, { headers: this.headers }).pipe(
        map((response: unknown) => {
          return this.mapEntityResponse(response);
        }),
      );
    } else throw new Error('Could not determine the full url');
  }

  // endregion

  // region protected, private helper methods
  /**
   * The context the reads of this service carry; none by default. A service whose entities are *definitions*
   * returns `definitionRead()`, so that a host's `definitionRevisionInterceptor` addresses its reads to the draft or
   * the released revision — writes always go to the draft and carry nothing.
   */
  protected readContext(): HttpContext | undefined {
    return undefined;
  }

  private contextWithExpectedErrors(expectedErrorStatuses: readonly number[]): HttpContext | undefined {
    const source = this.readContext();
    if (!expectedErrorStatuses.length) return source;

    const context = new HttpContext();
    if (source) {
      for (const token of source.keys()) context.set(token, source.get(token));
    }
    context.set(EXPECTED_ERROR_STATUSES, [...new Set([...context.get(EXPECTED_ERROR_STATUSES), ...expectedErrorStatuses])]);
    return context;
  }

  protected buildFullUrl(resourceUri: string, queryCondition: BaseEntityQueryCondition): string | undefined {
    const queryParams: Map<string, string> = new Map<string, string>();
    if (queryCondition.page !== undefined) queryParams.set('page', queryCondition.page.toString());
    if (queryCondition.pageSize !== undefined) queryParams.set('size', queryCondition.pageSize.toString());
    if (queryCondition.orderBys?.length) queryParams.set(this.sortParamName, this.buildOrder(queryCondition.orderBys));
    if (queryCondition.includeRetired) queryParams.set('includeRetired', 'true');
    if (queryCondition.asOf) queryParams.set('asOf', queryCondition.asOf);
    const rsql = this.buildRsql(queryCondition);
    if (rsql) queryParams.set(this.filterParamName, rsql);

    let params: Record<string, string> | undefined = {};
    if (queryParams.size > 0) {
      for (const [key, value] of queryParams) {
        params = { ...params, [key]: value };
      }
    } else params = undefined;

    if (queryCondition.pathParams !== undefined && queryCondition.pathParams.size != 0) {
      queryCondition.pathParams.forEach((value: string, key: string) => {
        const pathParam = '%{' + key + '}';
        resourceUri = resourceUri.replace(pathParam, value);
      });
    }

    const urlOptions = {
      path: resourceUri,
      hash: queryCondition.hash,
      queryParams: params,
    };
    return buildUrl(this.baseUrl, urlOptions);
  }

  protected buildRsql(queryCondition: BaseEntityQueryCondition): string | undefined {
    if (queryCondition.query) return queryCondition.query;
    if (queryCondition.filterGroup) return toRsql(queryCondition.filterGroup);
    if (queryCondition.filters?.length) return toRsql(queryCondition.filters);
    return undefined;
  }

  private buildOrder(orderBys: OrderBy[]): string {
    return orderBys.map((o) => `${o.property},${o.direction}`).join(',');
  }

  private mapPagedResponse(response: unknown): BaseEntityLoadResponse<PersistedEntity<Entity>> {
    const page = response as { content: unknown[]; number: number; size: number; totalElements: number; totalPages: number };
    const content = page.content.map((dto, index) => this.mapEntityResponse(dto, index));
    return {
      number: page.number,
      size: page.size,
      totalElements: page.totalElements,
      totalPages: page.totalPages,
      content,
    };
  }

  private mapSimpleResponse(response: unknown): PersistedEntity<Entity>[] | PersistedEntity<Entity> {
    if (Array.isArray(response)) {
      return response.map((dto, index) => {
        return this.mapEntityResponse(dto, index);
      });
    } else {
      return new Array(this.mapEntityResponse(response));
    }
  }

  private mapEntityResponse(response: unknown, index?: number): PersistedEntity<Entity> {
    const entity = this.entityMapper.fromDto(response, index);
    assertPersistedEntity(entity);
    return entity;
  }

  // endregion
}
