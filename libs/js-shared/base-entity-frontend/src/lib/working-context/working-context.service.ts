import { computed, DestroyRef, effect, inject, Injectable, Signal, signal, untracked } from '@angular/core';
import { ActivatedRouteSnapshot, NavigationEnd, NavigationSkipped, Router } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { firstValueFrom } from 'rxjs';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { BaseEntityDescriptorRegistry } from '../base-entity-facade/base-entity-descriptor.registry';
import { findRow, readRows, rowId } from '../base-entity-embedded/embedded-aggregate';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { DeleteConfirmationDialog, DeleteConfirmationDialogData } from '../dialogs/delete-confirmation.dialog';
import { DEFAULT_RECENT_CONTEXTS, WORKING_CONTEXT_DEFINITIONS, WorkingContextDefinition } from './working-context.definition';
import { ENTITY_STATE_ACTIONS, EntityStateSnapshot } from './entity-state-actions';
import { matchesConditions } from './working-context-attributes';
import { EntityRouteRegistry } from '../base-form-navigator/entity-route.registry';
import { BaseFormNavigatorSingletonStore, snakeCaseName } from '../base-form-navigator/base-form-navigator.store';
import { choose, chosenContexts, isComplete, openEntitySegment, openListUrl, openOwnerId, type RoutingRequest, targetUrl } from '../base-form-navigator/routing-request';
import { readWorkingContextLevels, switchContextInUrl, UNKNOWN_CONTEXT_OBJECT_ID, WORKING_CONTEXT_SEGMENT, WorkingContextRouteLevel } from './working-context.url';

/** A context the URL currently names, with what is known about its entity. */
export interface ActiveWorkingContext {
  name: string;
  id: string;
  definition: WorkingContextDefinition;
  /**
   * True when the URL names it by the entity's own address (`race/<id>/…`) rather than a `ctx` segment. Not the same as the
   * definition's `aggregate`: an application may declare a context for an entity that is addressed this way.
   */
  aggregate: boolean;
  descriptor: BaseEntityDescriptor | undefined;
  /** The entity as its store holds it now — so an edit saved in its form shows at once. `undefined` while loading. */
  entity: Record<string, unknown> | undefined;
  /** The URL of the context's root, `…/ctx/<name>/<id>`. */
  url: string;
}

const STORAGE_PREFIX = 'pp.workingContext.';

/**
 * Holds the active working contexts. **The URL is the source of truth**: what this service reports is read off
 * the current route (`ctx/<name>/<id>/...`), so a refresh, a deep link and a second device need nothing extra.
 * localStorage keeps the last id per context, as the fallback a context view opened without one restores, and the
 * recently active ids the picker offers.
 *
 * Selecting and clearing are navigations: they change the URL, and the route guards and this service follow it.
 */
@Injectable({ providedIn: 'root' })
export class WorkingContextService {
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly descriptorRegistry = inject(BaseEntityDescriptorRegistry);
  private readonly declared = inject(WORKING_CONTEXT_DEFINITIONS).flat();
  private readonly registered = signal<WorkingContextDefinition[]>([]);
  private readonly levels = signal<WorkingContextRouteLevel[]>([]);
  private readonly navigator = inject(BaseFormNavigatorSingletonStore);
  private readonly stateActions = inject(ENTITY_STATE_ACTIONS, { optional: true });
  private readonly snackBar = inject(MatSnackBar);
  /** What is known of each active entity's state, by `<entity>/<id>`, with the entity version it was read at. */
  private readonly snapshots = signal<Record<string, { version: unknown; snapshot: EntityStateSnapshot | undefined }>>({});
  private readonly snapshotsLoading = new Set<string>();
  private readonly entityRoutes = inject(EntityRouteRegistry);
  /** Where the user was heading when no context object was known, by context name — see {@link rememberTarget}. */
  private readonly pendingTargets = signal<Record<string, string>>({});
  /** The page each remembered target was sent to (the list offering the choice), by context name; leaving it forgets the target. */
  private readonly pendingAnchors = new Map<string, string>();

  /** Bumped whenever the remembered ids change, so {@link lastId} can be read reactively. */
  private readonly rememberedVersion = signal(0);

  /** True while a transition is being fired, so a second click does not fire another. */
  readonly firing = signal(false);

  /**
   * True while an application shell shows the contexts in a status bar of its own. The status bar inside the
   * entity tabs then leaves them out rather than showing them a second time.
   */
  readonly statusbarHostedByShell = signal(false);

  /** Every declared context. A later registration of a name replaces an earlier one. */
  readonly definitions: Signal<WorkingContextDefinition[]> = computed(() => {
    const byName = new Map<string, WorkingContextDefinition>();
    for (const definition of [...this.declared, ...this.registered()]) byName.set(definition.name, definition);
    return [...byName.values()];
  });

  /** The contexts the URL names an entity for, outermost first. */
  readonly active: Signal<ActiveWorkingContext[]> = computed(() => {
    const contexts: ActiveWorkingContext[] = [];
    for (const level of this.levelsWithRequested()) {
      const definition = this.definitionOf(level.name);
      if (level.id === undefined || !definition) continue;
      const descriptor = this.descriptorRegistry.getDescriptor(definition.entityName);
      // A context row is read from the payload of the context above it; every other context from its own store.
      const entity = definition.row
        ? this.rowEntity(definition, level.id, contexts.at(-1))
        : (this.storeOf(definition)
            ?.entities()
            .find((candidate) => candidate.id === level.id) as Record<string, unknown> | undefined);
      contexts.push({ name: level.name, id: level.id, definition, aggregate: level.aggregate, descriptor, entity, url: level.url });
    }
    return contexts;
  });

  /**
   * The URL's levels, preceded by the context objects a routing request chose that the URL does not name — a page that
   * is not below the object's own route, such as a list filtered by it, still shows the objects it was reached through.
   */
  private readonly levelsWithRequested = computed(() => {
    const request = this.navigator.routingRequest();
    const named = new Set(this.levels().map((level) => level.name));
    const requested = (request ? chosenContexts(request) : [])
      .filter((chosen) => !named.has(chosen.name))
      .map((chosen): WorkingContextRouteLevel => ({
        name: chosen.name,
        aggregate: true,
        id: chosen.id,
        url: chosen.url,
        baseUrl: chosen.url.slice(0, chosen.url.lastIndexOf('/', chosen.url.lastIndexOf('/') - 1)),
        rest: '',
      }));
    return [...requested, ...this.levels()];
  });

  constructor() {
    const subscription = this.router.events.subscribe((event) => {
      if (event instanceof NavigationEnd) {
        this.expirePendingTargets(event.urlAfterRedirects);
        this.readUrl();
      }
      // The list that offers the choice is also the normal list: asking for it again while on it is a normal route request.
      if (event instanceof NavigationSkipped) this.expirePendingTargets(event.url, this.router.url);
    });
    inject(DestroyRef).onDestroy(() => subscription.unsubscribe());
    this.readUrl();
    // Follows the active entities, and their saved changes: a new version is a new question to the state machine.
    effect(() => {
      for (const context of this.active()) if (!context.definition.row) untracked(() => void this.loadState(context));
    });
  }

  // region definitions
  /** Adds contexts declared at run-time — by an application definition loaded after bootstrap. Returns the undo. */
  register(definitions: WorkingContextDefinition[]): () => void {
    this.registered.update((current) => [...current, ...definitions]);
    return () => this.registered.update((current) => current.filter((candidate) => !definitions.includes(candidate)));
  }

  /**
   * The context of an entity that `canContextObject`: named like its URL segment, and addressed by its own URL
   * (`<aggregate>/<id>/<embedded>/list`) rather than a `ctx` segment. Created on first ask and then kept.
   */
  ensureAggregate(entityName: string): WorkingContextDefinition {
    const name = snakeCaseName(entityName);
    const existing = this.definitionOf(name);
    if (existing) return existing;

    const descriptor = this.descriptorRegistry.getDescriptor(entityName);
    // An embedded entity is a context row of whichever of its owners is itself a context, else of its first.
    const owners = descriptor?.isEmbedded ? descriptor.componentParents : [];
    const owner = owners.find((candidate) => this.definitionOf(snakeCaseName(candidate))) ?? owners[0];
    return owner ? this.ensureContextRow(entityName, owner) : this.addDefinition(name, { name, entityName, aggregate: true });
  }

  /**
   * The context of a row of the embedded entity `entityName`, picked inside the context of its owner `ownerEntityName`. Addressed by
   * the row's key in the aggregate's URL (`<aggregate>/<id>/<part>/<row key>/<its part>/list`). Created on first ask and then kept.
   */
  ensureContextRow(entityName: string, ownerEntityName: string): WorkingContextDefinition {
    const name = snakeCaseName(entityName);
    return this.definitionOf(name) ?? this.addDefinition(name, { name, entityName, aggregate: true, row: true, parent: snakeCaseName(ownerEntityName) });
  }

  private addDefinition(name: string, definition: WorkingContextDefinition): WorkingContextDefinition {
    this.registered.update((current) => [...current, definition]);
    return definition;
  }

  /**
   * What a context can be picked from: the rows of its store, or — a context row — the rows its owner's payload carries. Each is
   * paired with the key the URL names it by. Empty for a context row while its owner is not active.
   */
  candidates(name: string): Array<{ id: string; entity: Record<string, unknown> }> {
    const definition = this.definitionOf(name);
    if (!definition) return [];
    if (!definition.row) return (this.storeOf(definition)?.entities() ?? []).map((entity) => ({ id: String(entity.id), entity: entity as Record<string, unknown> }));

    const attr = this.rowsAttrOf(definition, this.current(definition.parent ?? '')?.definition);
    const owner = this.current(definition.parent ?? '')?.entity;
    return attr && owner ? readRows(owner, [], attr.attrName).map((row) => ({ id: rowId(row, attr.referenceIdField, attr.referenceIdFieldFallback), entity: row as Record<string, unknown> })) : [];
  }

  /** Remembers the URL a user asked for while no context object was known; {@link takeTarget} hands it back once one is chosen. */
  rememberTarget(name: string, url: string): void {
    this.pendingAnchors.delete(name);
    this.pendingTargets.update((current) => ({ ...current, [name]: url }));
  }

  /** The URL waiting for a context object, without consuming it — the list says where the user is headed. */
  pendingTarget(name: string): string | undefined {
    return this.pendingTargets()[name];
  }

  private takeTarget(name: string): string | undefined {
    const url = this.pendingTargets()[name];
    if (url !== undefined) this.dropTarget(name);
    return url;
  }

  private dropTarget(name: string): void {
    this.pendingAnchors.delete(name);
    this.pendingTargets.update(({ [name]: _dropped, ...rest }) => rest);
  }

  /**
   * A remembered target only matters while the user stays on the page that asked for the context object. The first navigation
   * that ends after it was remembered is that page; arriving anywhere else, such as a normal list route, forgets the target.
   */
  private expirePendingTargets(url: string, currentUrl?: string): void {
    const path = url.split(/[?#]/)[0];
    for (const name of Object.keys(this.pendingTargets())) {
      const anchor = this.pendingAnchors.get(name);
      // A skipped navigation with no anchor yet is the guard's redirect to the list the user is already on.
      if (anchor === undefined) this.pendingAnchors.set(name, (currentUrl ?? url).split(/[?#]/)[0]);
      else if (anchor !== path || currentUrl !== undefined) this.dropTarget(name);
    }
  }

  definitionOf(name: string): WorkingContextDefinition | undefined {
    return this.definitions().find((definition) => definition.name === name);
  }

  /** The contexts an entity type is the root of — what decides whether its list offers "Set as active". */
  definitionsForEntity(entityName: string): WorkingContextDefinition[] {
    return this.definitions().filter((definition) => definition.entityName === entityName);
  }
  // endregion

  // region active context
  current(name: string): ActiveWorkingContext | undefined {
    return this.active().find((context) => context.name === name);
  }

  /**
   * The id remembered for the context, once checked against what the store holds: a stale id is forgotten and `undefined` returned. A row
   * is checked among the rows of its owner, so a row context needs the owner's `scope` (its id).
   */
  async rememberedId(name: string, scope?: string): Promise<string | undefined> {
    const id = this.lastId(name, scope);
    const definition = this.definitionOf(name);
    if (id === undefined || !definition) return undefined;

    let valid: boolean;
    if (!definition.row) valid = (await this.load(name, id)) !== undefined;
    else valid = scope !== undefined && (await this.load(definition.parent ?? '', scope)) !== undefined && this.candidates(name).some((candidate) => candidate.id === id);
    if (valid) return id;
    this.forget(name, id, scope);
    return undefined;
  }

  /**
   * Fills the open context objects of the routing request the navigator holds from what was remembered, in order, and stops at the first
   * one with nothing remembered. Each filled choice is adopted into the request, so the next can be checked against it. Resolves the URL
   * to go to: the target once every object is chosen, otherwise the list that offers the first open one.
   */
  async resolveRememberedRequest(): Promise<string | undefined> {
    let request = this.navigator.routingRequest();
    if (!request) return undefined;
    while (!isComplete(request)) {
      const name = openEntitySegment(request);
      const id = name === undefined ? undefined : await this.rememberedId(name, this.requestScope(name, request));
      if (id === undefined) break;
      request = choose(request, id);
      this.navigator.adoptRoutingRequest(request, targetUrl(request));
    }
    const url = isComplete(request) ? targetUrl(request) : openListUrl(request);
    if (url !== undefined) this.navigator.adoptRoutingRequest(request, url);
    return url;
  }

  /** Chooses `id` for the routing request's open context object, and remembers it, so the next request for that object can fill it in. */
  chooseRequested(id: string): Promise<void> {
    const request = this.navigator.routingRequest();
    const name = request && openEntitySegment(request);
    if (request && name !== undefined) this.remember(name, id, this.requestScope(name, request));
    return this.navigator.chooseRoutingContext(id);
  }

  /** The owner id a row context is remembered under, when `name` is a row of the open object of `request`; `undefined` otherwise. */
  private requestScope(name: string, request: RoutingRequest): string | undefined {
    return this.definitionOf(name)?.row ? openOwnerId(request) : undefined;
  }

  /** The entity behind an id, from its store or — when the store does not hold it yet — loaded into it. */
  async load(name: string, id: string, expectedErrorStatuses: readonly number[] = []): Promise<Record<string, unknown> | undefined> {
    const definition = this.definitionOf(name);
    const store = definition ? this.storeOf(definition) : undefined;
    if (!store) return undefined;
    const held = store.entities().find((candidate) => candidate.id === id);
    const entity = (held ?? (expectedErrorStatuses.length ? await store.reload(id, expectedErrorStatuses) : await store.reload(id))) as Record<string, unknown> | undefined;
    if (!entity && expectedErrorStatuses.includes(404)) this.forget(name, id);
    return entity;
  }

  /**
   * Makes `id` the active entity of the context, by navigating to it. Inside the context the user stays on the
   * view they are on; from outside it they land on the context's first view. Selecting a parent drops its child
   * contexts from the URL, because their entities belong to the parent being left.
   *
   * Resolves `false` when the user declined the switch, or when the context cannot be addressed from here — a
   * child context while its parent is not active.
   */
  async select(name: string, id: string): Promise<boolean> {
    const definition = this.definitionOf(name);
    if (!definition) return false;
    const current = this.current(name);
    if (current?.id === id) return this.router.navigateByUrl(current.url);
    if (current && !(await this.confirmLeaving(current))) return false;

    // An object chosen for a routing request is replaced in the request, which then continues to the page it asks for.
    const scope = this.scopeOf(definition);
    if (await this.navigator.rechooseRoutingContext(name, id)) {
      this.remember(name, id, scope);
      return true;
    }

    const inPlace = this.inPlaceUrlFor(name, id);
    if (inPlace !== undefined) {
      this.remember(name, id, scope);
      return this.router.navigateByUrl(inPlace);
    }

    const url = definition.aggregate ? this.aggregateUrlFor(definition, id) : this.urlFor(definition, id);
    if (url === undefined) return false;
    this.remember(name, id, scope);
    // A context object chosen from its own list with no page waiting is only remembered: the user stays on the list.
    return url === null ? true : this.router.navigateByUrl(url);
  }

  /** Leaves the context: the view stays, showing its empty state. The stored fallback is dropped with it. */
  async clear(name: string): Promise<boolean> {
    const level = this.levels().find((candidate) => candidate.name === name);
    const current = this.current(name);
    if (!level && !current) return false;
    if (current && !(await this.confirmLeaving(current))) return false;

    this.forgetLast(this.scoped(name, this.scopeOf(this.definitionOf(name))));
    // The cleared object is no longer the current one either, or the list to choose from would still name it.
    if (current) this.storeOf(current.definition)?.clearCurrentEntity();
    if (await this.navigator.rechooseRoutingContext(name)) return true;
    if (!level) return false;
    // A context object's URL keeps its view and asks for the object again; its guard sends the user to the list to choose.
    if (level.aggregate) return this.router.navigateByUrl(`${level.baseUrl}/${UNKNOWN_CONTEXT_OBJECT_ID}${level.rest}`);
    return this.router.navigateByUrl(`${level.baseUrl}/${WORKING_CONTEXT_SEGMENT}/${name}${level.id === undefined ? level.rest : this.viewOf(level.rest)}`);
  }

  /** Whether leaving the active entity of the context should be confirmed first — see `confirmSwitchWhen`. */
  needsConfirmation(context: ActiveWorkingContext): boolean {
    return matchesConditions(context.entity, context.definition.confirmSwitchWhen, context.descriptor, this.stateAttributeOf(context));
  }
  // endregion

  // region state
  /** The active entity's state and the transitions it can take; `undefined` until known, or when no state machine governs it. */
  stateOf(name: string): EntityStateSnapshot | undefined {
    const context = this.current(name);
    return context ? this.snapshots()[this.stateKey(context)]?.snapshot : undefined;
  }

  /** The attribute holding the entity's state, as its state machine names it — what `state` in a declaration means. */
  stateAttributeOf(context: ActiveWorkingContext): string | undefined {
    return this.snapshots()[this.stateKey(context)]?.snapshot?.stateAttribute;
  }

  /**
   * Fires a transition of the active entity of the context, tells the user what came of it and reloads the entity —
   * which refreshes the badge and the transitions on offer, since both follow the entity's version.
   * Resolves `true` when the transition ran.
   */
  async fire(name: string, triggerKey: string): Promise<boolean> {
    const context = this.current(name);
    if (!context || !this.stateActions || this.firing()) return false;
    this.firing.set(true);
    try {
      const version = Number((context.entity as { version?: number } | undefined)?.version ?? 0);
      const result = await this.stateActions.fire(context.definition.entityName, context.id, triggerKey, version);
      this.snackBar.open(result.message, undefined, { duration: 4000 });
      await this.storeOf(context.definition)?.reload(context.id);
      return result.success;
    } finally {
      this.firing.set(false);
    }
  }
  // endregion

  // region persistence
  /** The ids of the context's recently active entities, most recent first. */
  recent(name: string, scope?: string): string[] {
    const limit = this.definitionOf(name)?.picker?.recent ?? DEFAULT_RECENT_CONTEXTS;
    return this.readList(this.scoped(name, scope), 'recent').slice(0, limit);
  }

  /** The id of the context above a context row, which its remembered rows are kept per — a lap belongs to its race. */
  scopeOf(definition: WorkingContextDefinition | undefined): string | undefined {
    return definition?.row ? this.current(definition.parent ?? '')?.id : undefined;
  }

  /** The id a context view opened without a context restores, when the context persists to localStorage. */
  lastId(name: string, scope?: string): string | undefined {
    this.rememberedVersion();
    if (this.definitionOf(name)?.persist === 'url') return undefined;
    return this.storage()?.getItem(STORAGE_PREFIX + this.scoped(name, scope) + '.last') ?? undefined;
  }

  /** `scope` keeps the remembered ids of a context row apart per owner — see {@link scopeOf}. */
  remember(name: string, id: string, scope?: string): void {
    const storage = this.storage();
    const key = this.scoped(name, scope);
    if (!storage) return;
    storage.setItem(STORAGE_PREFIX + key + '.last', id);
    const recent = [id, ...this.readList(key, 'recent').filter((candidate) => candidate !== id)].slice(0, 10);
    storage.setItem(STORAGE_PREFIX + key + '.recent', JSON.stringify(recent));
    this.rememberedVersion.update((version) => version + 1);
  }

  /** Drops an id that no longer resolves, so neither the fallback nor the picker offers it again. */
  forget(name: string, id: string, scope?: string): void {
    const storage = this.storage();
    const key = this.scoped(name, scope);
    if (!storage) return;
    if (storage.getItem(STORAGE_PREFIX + key + '.last') === id) this.forgetLast(key);
    storage.setItem(STORAGE_PREFIX + key + '.recent', JSON.stringify(this.readList(key, 'recent').filter((candidate) => candidate !== id)));
  }
  // endregion

  // region private helper methods
  private scoped(name: string, scope: string | undefined): string {
    return scope === undefined ? name : `${name}@${scope}`;
  }

  /** The attribute of the owner's descriptor that carries a context row's entity. */
  private rowsAttrOf(definition: WorkingContextDefinition, owner: WorkingContextDefinition | undefined) {
    return owner ? this.descriptorRegistry.getDescriptor(owner.entityName)?.embeddedAttrFor(definition.entityName) : undefined;
  }

  private rowEntity(definition: WorkingContextDefinition, id: string, owner: ActiveWorkingContext | undefined): Record<string, unknown> | undefined {
    const attr = this.rowsAttrOf(definition, owner?.definition);
    if (!attr || !owner?.entity || owner.name !== definition.parent) return undefined;
    return findRow(readRows(owner.entity, [], attr.attrName), id, attr.referenceIdField, attr.referenceIdFieldFallback) as Record<string, unknown> | undefined;
  }

  private stateKey(context: ActiveWorkingContext): string {
    return `${context.definition.entityName}/${context.id}`;
  }

  private async loadState(context: ActiveWorkingContext): Promise<void> {
    if (!this.stateActions || !context.entity) return;
    const key = this.stateKey(context);
    const version = (context.entity as { version?: unknown }).version;
    const loadKey = `${key}@${String(version)}`;
    if (this.snapshots()[key]?.version === version || this.snapshotsLoading.has(loadKey)) return;

    this.snapshotsLoading.add(loadKey);
    try {
      const snapshot = await this.stateActions.stateOf(context.definition.entityName, context.id).catch(() => undefined);
      this.snapshots.update((current) => ({ ...current, [key]: { version, snapshot } }));
    } finally {
      this.snapshotsLoading.delete(loadKey);
    }
  }

  private readUrl(): void {
    let snapshot: ActivatedRouteSnapshot | null = this.router.routerState.snapshot.root;
    while (snapshot?.firstChild) snapshot = snapshot.firstChild;
    this.levels.set(readWorkingContextLevels(snapshot));
  }

  private storeOf(definition: WorkingContextDefinition): BaseEntityStoreApi<BaseEntity> | undefined {
    return this.descriptorRegistry.getStore<BaseEntityStoreApi<BaseEntity>>(definition.entityName);
  }

  private urlFor(definition: WorkingContextDefinition, id: string): string | undefined {
    const segment = `/${WORKING_CONTEXT_SEGMENT}/${definition.name}/${encodeURIComponent(id)}`;
    const level = this.levels().find((candidate) => candidate.name === definition.name);
    // The empty state keeps the whole view the user asked for; switching from another entity keeps only the
    // view's first segment, since anything below it addressed the entity being left.
    if (level) return level.baseUrl + segment + (level.id === undefined ? level.rest : this.viewOf(level.rest));

    if (definition.parent) {
      const parent = this.levels().find((candidate) => candidate.name === definition.parent && candidate.id !== undefined);
      return parent ? parent.url + segment : undefined;
    }
    return (definition.basePath ?? '').replace(/\/$/, '') + segment;
  }

  /**
   * Where choosing `id` leads: back to the URL the user was refused at while none was known; otherwise the view they are on,
   * for another object; otherwise `null` — nowhere, the choice is only remembered.
   */
  private aggregateUrlFor(definition: WorkingContextDefinition, id: string): string | null | undefined {
    const segment = encodeURIComponent(id);
    const target = this.takeTarget(definition.name);
    if (target) return target.replace(`/${UNKNOWN_CONTEXT_OBJECT_ID}`, `/${segment}`);

    const level = this.levels().find((candidate) => candidate.name === definition.name && candidate.aggregate);
    // Switching keeps the kind of part being listed, not a row of the object being left.
    if (level) return `${level.baseUrl}/${segment}${this.viewOf(level.rest) ? this.viewOf(level.rest) + '/list' : ''}`;

    // Outside the context (the aggregate's own list), with nowhere asked for: remember only.
    return null;
  }

  /**
   * A context object switched on a feature page (not its own list): the same page with the object replaced, so the user
   * stays on it. `undefined` for anything else, which keeps the list and application-context rules.
   */
  private inPlaceUrlFor(name: string, id: string): string | undefined {
    if (this.pendingTarget(name)) return undefined;
    const url = this.router.url;
    if (url.split('?')[0].endsWith('/list')) return undefined;
    const levels = this.levels();
    const index = levels.findIndex((level) => level.name === name);
    if (index < 0 || !levels[index].aggregate) return undefined;
    // A child context below the one being switched addressed the entity being left, so the existing rule drops it.
    if (levels.slice(index + 1).some((level) => !level.aggregate && level.id !== undefined)) return undefined;
    return switchContextInUrl(url, levels, name, id);
  }

  /** The first segment of the view inside a context — not a nested `ctx`, which belongs to the entity being left. */
  private viewOf(rest: string): string {
    const first = rest.split('/')[1];
    return first && first !== WORKING_CONTEXT_SEGMENT ? '/' + first : '';
  }

  private async confirmLeaving(context: ActiveWorkingContext): Promise<boolean> {
    if (!this.needsConfirmation(context)) return true;
    const data: DeleteConfirmationDialogData = {
      titleKey: 'base_entity.working_context.confirm_switch.title',
      contentKey: 'base_entity.working_context.confirm_switch.content',
      contentParams: { entity: String(context.entity?.[context.descriptor?.titleAttrName() ?? 'id'] ?? context.id) },
      cancelButtonKey: 'base_entity.working_context.confirm_switch.cancel_button',
      confirmButtonKey: 'base_entity.working_context.confirm_switch.confirm_button',
    };
    const confirmed = await firstValueFrom(this.dialog.open(DeleteConfirmationDialog, { data }).afterClosed());
    return confirmed === true;
  }

  private forgetLast(name: string): void {
    this.storage()?.removeItem(STORAGE_PREFIX + name + '.last');
    this.rememberedVersion.update((version) => version + 1);
  }

  private readList(name: string, key: string): string[] {
    try {
      const parsed = JSON.parse(this.storage()?.getItem(STORAGE_PREFIX + name + '.' + key) ?? '[]');
      return Array.isArray(parsed) ? parsed.filter((item): item is string => typeof item === 'string') : [];
    } catch {
      return [];
    }
  }

  /** localStorage, or nothing where there is none (server rendering) or it is blocked. */
  private storage(): Storage | undefined {
    try {
      return typeof localStorage === 'undefined' ? undefined : localStorage;
    } catch {
      return undefined;
    }
  }
  // endregion
}
