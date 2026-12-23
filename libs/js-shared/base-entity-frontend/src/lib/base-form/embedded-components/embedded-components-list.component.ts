import { Component, computed, effect, inject, OnInit, signal, Signal, untracked } from '@angular/core';
import { NgClass, NgStyle } from '@angular/common';
import { CdkDrag, CdkDragDrop, CdkDropList } from '@angular/cdk/drag-drop';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { filter } from 'rxjs';
import { v4 as uuidv4 } from 'uuid';
import { FormControlType } from '../../base-entity/abstact-attr.descriptor';
import { BaseEntity } from '../../base-entity/base-entity';
import { filterAttributeDescriptors } from '../../base-entity/filter-attr-descriptor';
import { EmbeddedRow, moveRow, rowId } from '../../base-entity-embedded/embedded-aggregate';
import { EmbeddedAggregateAccessor } from '../../base-entity-embedded/embedded-aggregate.accessor';
import { BaseEntityStoreApi } from '../../base-entity-store/base-entity.store';
import { BaseUrlSegments } from '../../base-form-navigator/base-url-segments';
import { DeleteConfirmationDialog, DeleteConfirmationDialogData } from '../../dialogs/delete-confirmation.dialog';
import { ForeignKeyLabels } from '../foreign-key/foreign-key-labels';
import { EntityLabelPipe, translateLabel } from '../../i18n/entity-label.pipe';
import { BaseFormControlComponent } from '../base-form-control.component';
import { EmbeddedComponentRefComponent } from './embedded-component-ref.component';

/**
 * To-many **containment** whose parts have no table of their own — the child's payload travels inside this
 * entity's payload, the way a sub-document does in a document store.
 *
 * The rows are only listed here; a row opens the child's own form, on a route nested below this one. That is
 * what keeps a parent with many children, or with children that have children of their own, readable — and
 * the child gets the full generated form rather than a cramped inline copy of it.
 *
 * The rows come from the child's own store, which reads them out of this entity's payload
 * (`EmbeddedEntityService`), so adding, editing and deleting a child all go through the same
 * List → Store → Service path as any other entity. What differs is only where that service writes: the
 * containing document, staged in its store and saved as a whole by this entity's own Save. For a part that is persisted through an endpoint of its own, see
 * `COMPONENTS`; for one that merely points at an independent entity, `RELATED_ENTITIES`.
 */
@Component({
  selector: 'app-embedded-components-list',
  standalone: true,
  imports: [NgClass, NgStyle, CdkDrag, CdkDropList, EmbeddedComponentRefComponent, MatButton, MatIcon, EntityLabelPipe, TranslocoPipe],
  template: `
    @if (config().visible) {
      <div class="row">
        <fieldset class="base-entity-form-field" tabindex="0" [ngClass]="config().styleClass" [ngStyle]="config().style">
          <legend [ngClass]="config().labelClass">
            <!-- A long list can be folded away: the rows stay in the document, only their display is hidden. -->
            <button
              type="button"
              class="embedded-list-toggle"
              [attr.data-testid]="config().attrName + '-toggle-list'"
              [attr.aria-expanded]="listVisible()"
              [attr.aria-label]="(listVisible() ? 'base_entity.embedded_components.hide_list' : 'base_entity.embedded_components.show_list') | transloco"
              [title]="(listVisible() ? 'base_entity.embedded_components.hide_list' : 'base_entity.embedded_components.show_list') | transloco"
              (click)="toggleList()"
            >
              {{ listVisible() ? '−' : '+' }}
            </button>
            {{ config().i18nKey() | ppLabel: config().label }}
          </legend>
          @if (!listVisible()) {
            <p class="base-entity-form-hint" [attr.data-testid]="config().attrName + '-hidden-count'">{{ 'base_entity.embedded_components.hidden_count' | transloco: { count: rows().length } }}</p>
          }
          @if (listVisible()) {
            <ul [id]="config().attrName" class="base-entity-form-list" cdkDropList [cdkDropListDisabled]="!reorderable()" (cdkDropListDropped)="dropComponent($event)">
              @for (row of rows(); track rowKey(row); let index = $index, first = $first, last = $last) {
                <li cdkDrag cdkDragLockAxis="y">
                  <app-embedded-component-ref
                    [displayName]="displayName(row, index)"
                    [disabled]="config().disabled"
                    [ordered]="reorderable()"
                    [first]="first"
                    [last]="last"
                    (openRequested)="openComponent(row)"
                    (deleteRequested)="deleteComponent(row)"
                    (moveUpRequested)="moveComponent(row, index - 1)"
                    (moveDownRequested)="moveComponent(row, index + 1)"
                  />
                </li>
              }
            </ul>
          }
          @if (!config().disabled) {
            @if (ownerIsPersisted()) {
              <button type="button" mat-button class="base-entity-form-focus-action" [title]="addComponentTitle()" [attr.aria-label]="addComponentTitle()" (click)="addComponent()">
                <mat-icon>add</mat-icon>
                {{ addComponentTitle() }}
              </button>
            } @else {
              <p class="base-entity-form-hint">{{ 'base_entity.embedded_components.save_owner_first' | transloco: { entity: linkedEntityLabel() } }}</p>
            }
          }
        </fieldset>
      </div>
    }
  `,
  styleUrls: ['../base-entity-form.css'],
})
export class EmbeddedComponentsListComponent<Entity extends BaseEntity> extends BaseFormControlComponent<Entity> implements OnInit {
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  private readonly aggregateAccessor = inject(EmbeddedAggregateAccessor);
  private readonly foreignKeyLabels = inject(ForeignKeyLabels);
  private readonly componentStore = computed<BaseEntityStoreApi<BaseEntity> | undefined>(() => this.descriptorRegistry.getStore<BaseEntityStoreApi<BaseEntity>>(this.linkedEntityName()));

  /**
   * The child's store holds exactly this attribute's rows: it resolves them from the containing document
   * through the route, so it is already scoped to the entity this form is editing.
   */
  private readonly storedRows: Signal<EmbeddedRow[]> = computed(() => this.componentStore()?.entities() ?? []);

  /**
   * The row keys in the order the user arranged them, until the owner is saved. `undefined` means the stored
   * order stands.
   *
   * A key order rather than the rows themselves, so that a child saved or deleted in the meantime — which
   * rewrites the stored rows — is picked up without losing the arrangement.
   */
  private readonly pendingOrder = signal<string[] | undefined>(undefined);

  /** The rows as listed: the child store's, in the pending order if the user has rearranged them. */
  readonly rows: Signal<EmbeddedRow[]> = computed(() => {
    const rows = this.storedRows();
    const order = this.pendingOrder();
    return order ? arrangeRows(rows, order, (row) => this.rowKey(row)) : rows;
  });

  /** Only an `ordered` attribute of an editable form offers reordering, and only once there is something to order. */
  /** Whether the rows are listed. Shown by default; the user may fold a long list away, which changes nothing but the display. */
  readonly listVisible = signal(true);

  toggleList(): void {
    this.listVisible.update((visible) => !visible);
  }

  readonly reorderable = computed(() => this.config().ordered && !this.config().disabled && this.rows().length > 1);

  constructor() {
    super();
    this.registerRowReload();
    this.registerFormControlSync();
    this.registerStagedChangeMark();
    this.registerStableRowIds();
  }

  ngOnInit(): void {
    this.assertContainmentContract();
    this.assignMissingStableIds();
  }

  rowKey(row: EmbeddedRow): string {
    return rowId(row, this.config().referenceIdField, this.config().referenceIdFieldFallback);
  }

  /** The child's identifying text, falling back to whatever identifies it at all, then to its position. */
  displayName(row: EmbeddedRow, index: number): string {
    const descriptor = this.linkedEntityDescriptor();
    const attrName = descriptor?.componentIdentification();
    const own = attrName ? (row as Record<string, unknown>)[attrName] : undefined;
    const identifyingAttribute = attrName ? filterAttributeDescriptors(descriptor?.attrDescriptors ?? []).find((attribute) => attribute.attrName === attrName) : undefined;
    if (identifyingAttribute?.formControlType === FormControlType.FOREIGN_KEY) {
      const snapshot = (row as Record<string, unknown>)[`${attrName}$snapshot`];
      const label = this.foreignKeyLabels.labelOf(identifyingAttribute.linkedEntityType, own, undefined, snapshot as Record<string, unknown> | null | undefined);
      if (label) return label;
    }
    if (own !== undefined && own !== null && String(own).length > 0) return String(own);

    return this.rowKey(row) || `${this.linkedEntityName()} ${index + 1}`;
  }

  linkedEntityLabel(): string {
    const descriptor = this.linkedEntityDescriptor();
    return descriptor ? translateLabel(this.transloco, descriptor.i18nKey(), descriptor.entityName) : this.linkedEntityName();
  }

  addComponentTitle(): string {
    return 'Add ' + this.linkedEntityName();
  }

  /**
   * An embedded row is stored inside its owner, so there is nowhere to put one until the owner exists.
   *
   * Read off the route rather than off the entity: an id is no evidence of a document, because an entity type
   * may well assign itself one at construction (`new TestEntity()` mints a uuid), which would make an unsaved
   * owner look persisted and offer an add button writing into a document that is not there. The URL is what
   * the child's own store resolves the rows through anyway, and it says `new` while the owner is unsaved.
   * The entity's id remains the fallback for an application whose routes carry no entity name.
   */
  ownerIsPersisted(): boolean {
    const ownerLevel = this.formNavigator.breadcrumb().find((level) => level.entityName === this.entityName());
    if (!ownerLevel) return Boolean(this.entity()?.id);

    return ownerLevel.entityId !== undefined && ownerLevel.entityId !== BaseUrlSegments.NewEntity;
  }

  openComponent(row: EmbeddedRow): void {
    void this.formNavigator.navigateToEmbedded(this.linkedEntityName(), this.rowKey(row));
  }

  /** A new child is created on its own form, the same way an existing one is edited. */
  addComponent(): void {
    if (this.config().disabled || !this.ownerIsPersisted()) return;

    void this.formNavigator.navigateToEmbedded(this.linkedEntityName(), BaseUrlSegments.NewEntity);
  }

  /** Destroys the child — an embedded component has no existence outside this payload — after confirmation. */
  deleteComponent(row: EmbeddedRow): void {
    if (this.config().disabled) return;

    const dialogData: DeleteConfirmationDialogData = {
      titleKey: 'base_entity.delete_component_confirmation_dialog.title',
      contentKey: 'base_entity.delete_component_confirmation_dialog.content',
      contentParams: { componentName: this.displayName(row, this.rows().indexOf(row)) },
      cancelButtonKey: 'base_entity.delete_component_confirmation_dialog.cancel_button',
      confirmButtonKey: 'base_entity.delete_component_confirmation_dialog.delete_button',
    };

    this.dialog
      .open(DeleteConfirmationDialog, { data: dialogData })
      .afterClosed()
      .pipe(filter((confirmed): confirmed is true => confirmed === true))
      .subscribe(() => void this.componentStore()?.delete(this.rowKey(row)));
  }

  /**
   * Repositions a row. Like adding, editing or deleting a child, it is persisted by the owner's Save; unlike
   * them it does not go through the child's store at all — the order is an attribute *of the owner* — so it
   * is kept as a pending arrangement and only dirties the owner's form.
   */
  moveComponent(row: EmbeddedRow, toIndex: number): void {
    if (!this.reorderable() || toIndex < 0 || toIndex >= this.rows().length) return;

    const moved = moveRow(this.rows(), this.rowKey(row), toIndex, this.config().referenceIdField, this.config().referenceIdFieldFallback);
    this.pendingOrder.set(moved.map((candidate) => this.rowKey(candidate)));
    this.formGroup?.get(this.config().attrName)?.markAsDirty();
  }

  dropComponent(event: CdkDragDrop<unknown>): void {
    if (event.previousIndex === event.currentIndex) return;

    const row = this.rows()[event.previousIndex];
    if (row) this.moveComponent(row, event.currentIndex);
  }

  // region protected, private helper methods
  /**
   * Both declarations — this attribute's control type and the child's own descriptor — are written by hand
   * and have to agree; checking at first render names both sides instead of silently rendering a list whose
   * rows go nowhere on save.
   */
  private assertContainmentContract(): void {
    const linkedEntityName = this.linkedEntityName();
    const descriptor = this.linkedEntityDescriptor();
    const attrName = this.config().attrName;

    if (!descriptor) {
      throw new Error(`'${attrName}' references '${linkedEntityName}', which is not registered in BASE_ENTITY_FACADE_REGISTRY.`);
    }
    if (!descriptor.isComponentOf(this.entityName())) {
      throw new Error(`'${attrName}' declares '${linkedEntityName}' a component, but that entity does not name '${this.entityName()}' as its componentParent.`);
    }
    if (!descriptor.isEmbedded) {
      throw new Error(`'${linkedEntityName}' is not an embedded component, so '${attrName}' has to use FormControlType.COMPONENTS.`);
    }
  }

  /** Existing embedded rows with a foreign-key title need distinct URLs even when the kind repeats. */
  private assignMissingStableIds(): void {
    const { referenceIdField, referenceIdFieldFallback } = this.config();
    if ((referenceIdField ?? 'id') !== 'id' || !referenceIdFieldFallback) return;

    let changed = false;
    const seen = new Set<string>();
    const rows = this.rows();
    for (const row of rows) {
      const payload = row as Record<string, unknown>;
      const currentId = typeof payload['id'] === 'string' ? payload['id'] : '';
      if (!currentId || seen.has(currentId)) {
        payload['id'] = uuidv4();
        changed = true;
      }
      seen.add(payload['id'] as string);
    }

    if (!changed) return;
    const control = this.formGroup?.get(this.config().attrName);
    control?.setValue(rows, { emitEvent: false });
    control?.markAsDirty();
  }

  private registerStableRowIds(): void {
    effect(() => {
      this.rows();
      untracked(() => this.assignMissingStableIds());
    });
  }

  /**
   * Re-reads the rows whenever the containing document changes.
   *
   * The child's store holds a projection of that document, and it is a root singleton shared by every owner
   * of this child type — so its rows are stale both before the document has loaded (a form opened directly on
   * a URL) and after the user moves to a different owner. Depending on the document itself covers both, and
   * cannot loop: the reload writes to the child's store, never to the root's.
   */
  private registerRowReload(): void {
    effect(() => {
      this.aggregateAccessor.rootStoreFor(this.linkedEntityName())?.entities();
      untracked(() => this.componentStore()?.load({}));
    });
  }

  /**
   * Mirrors the rows into this attribute's control. A child's save stages the containing document in its
   * store, so the control would otherwise still hold the array as it looked when the form was built — and the
   * owner's own save, which merges `form.value` over the entity, would write that stale array back.
   *
   * While the document holds staged child changes the control is also dirtied: they are edits the owner's
   * Save still has to carry, and the Save button is what tells the user so. Rows merely loaded from the
   * server leave it pristine.
   */
  private registerFormControlSync(): void {
    effect(() => {
      const rows = this.rows();
      const control = this.formGroup?.get(this.config().attrName);
      if (!control) return;

      control.setValue(rows, { emitEvent: false });
      untracked(() => {
        if (this.documentHasStagedChanges()) control.markAsDirty();
      });
    });
  }

  /**
   * Dirties the control whenever the containing document gains staged child changes. The sync above only runs
   * when the rows change, which can happen before the child stages its edit; reading the root's staged ids here
   * makes the mark follow the staging itself, so this form's Save is enabled for it too.
   */
  private registerStagedChangeMark(): void {
    effect(() => {
      this.aggregateAccessor.rootStoreFor(this.linkedEntityName())?.stagedIds();
      untracked(() => {
        if (this.documentHasStagedChanges()) this.formGroup?.get(this.config().attrName)?.markAsDirty();
      });
    });
  }

  /** Whether the document these rows live in holds child changes its Save has not persisted yet. */
  private documentHasStagedChanges(): boolean {
    const resolved = this.aggregateAccessor.resolve(this.linkedEntityName());
    return resolved !== undefined && resolved.rootStore.hasStagedChanges(resolved.context.rootId);
  }
  // endregion
}

/**
 * `rows` in the order of `keys`. A row the order does not know — a child added since the user rearranged the
 * list — keeps its place at the end; a key whose row has gone is skipped.
 */
function arrangeRows(rows: EmbeddedRow[], keys: string[], keyOf: (row: EmbeddedRow) => string): EmbeddedRow[] {
  const byKey = new Map(rows.map((row) => [keyOf(row), row]));
  const arranged = keys.flatMap((key): EmbeddedRow[] => {
    const row = byKey.get(key);
    return row ? [row] : [];
  });
  return [...arranged, ...rows.filter((row) => !keys.includes(keyOf(row)))];
}
