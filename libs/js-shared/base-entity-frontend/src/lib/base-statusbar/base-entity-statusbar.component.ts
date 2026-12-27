import { Component, computed, inject, input, OnInit, Signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatToolbar } from '@angular/material/toolbar';
import { MatIcon } from '@angular/material/icon';
import { TranslocoPipe } from '@jsverse/transloco';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { BaseFormNavigatorSingletonStore } from '../base-form-navigator/base-form-navigator.store';
import { UnsavedChangesRegistry } from '../base-form/unsaved-changes/unsaved-changes.registry';
import { RuleViolationsSingletonStore } from '../rule-engine/rule-violations.store';
import { WorkingContextService } from '../working-context/working-context.service';
import { WorkingContextCrumbsComponent } from '../working-context/working-context-crumbs.component';
import { BaseEntityStatusbarService } from './base-entity-statusbar.service';
import { EntityCrumb } from './breadcrumb.strategy';
import { EntityBreadcrumbService } from './entity-breadcrumb.service';

/**
 * Says which record is open, and — when it was reached through the entities that contain it — how it was
 * reached.
 *
 * Embedded components nest arbitrarily deep (`Test Entity` → `Embedded Component` → `Embedded Detail`), and
 * each level's screen replaces the previous one rather than nesting inside it. The breadcrumb is what makes
 * that legible: it is the one place the hierarchy is shown, and the way back up. It is read from the URL
 * (`BaseFormNavigatorSingletonStore.breadcrumb`), so it describes a deep link or a refresh exactly as it
 * describes a drill-down.
 */
@Component({
  selector: 'base-entity-statusbar',
  standalone: true,
  imports: [CommonModule, MatToolbar, MatIcon, TranslocoPipe, WorkingContextCrumbsComponent],
  template: `
    <mat-toolbar *ngIf="isVisible()">
      <nav class="breadcrumb" [attr.aria-label]="'base_entity.statusbar.breadcrumb_label' | transloco">
        @if (showsContexts()) {
          <pp-working-context-crumbs />
          @if (crumbs().length > 0) {
            <mat-icon class="crumb-separator">chevron_right</mat-icon>
          }
        }
        @for (crumb of crumbs(); track $index; let index = $index; let isLast = $last) {
          @if (isLast) {
            <span class="crumb crumb-current" [attr.data-testid]="crumb.testId" [title]="crumb.label">{{ crumb.title }}</span>
          } @else {
            <button type="button" class="crumb crumb-link" [attr.data-testid]="crumb.testId" [title]="crumb.label" (click)="onNavigateToCrumb(index)">{{ crumb.title }}</button>
            <mat-icon class="crumb-separator">chevron_right</mat-icon>
          }
        }
      </nav>
      <span class="statusbar-spacer"></span>
      @if (hasUnsavedChanges()) {
        <span class="chip unsaved-changes" data-testid="unsaved-changes-indicator" role="status" [title]="'base_entity.statusbar.unsaved_changes_hint' | transloco: { entity: crumbs()[0].label }">
          <mat-icon>edit_note</mat-icon>
          <span>{{ 'base_entity.statusbar.unsaved_changes' | transloco }}</span>
        </span>
      }
      <div class="rule-summary" *ngIf="showViolationSummary()">
        <span class="chip severity-error" *ngIf="errorCount() > 0">
          <mat-icon>error</mat-icon>
          <span>{{ errorCount() }}</span>
        </span>
        <span class="chip severity-warning" *ngIf="warningCount() > 0">
          <mat-icon>warning</mat-icon>
          <span>{{ warningCount() }}</span>
        </span>
        <span class="chip severity-info" *ngIf="infoCount() > 0">
          <mat-icon>info</mat-icon>
          <span>{{ infoCount() }}</span>
        </span>
      </div>
    </mat-toolbar>
  `,
  styles: [
    `
      mat-toolbar {
        background-color: #ffffff;
        border-radius: 6px;
        margin-bottom: 3px;
      }
      .statusbar-spacer {
        flex: 1 1 auto;
      }
      .breadcrumb {
        display: flex;
        align-items: center;
        min-width: 0;
        gap: 2px;
      }
      .crumb {
        overflow: hidden;
        max-width: 24ch;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
      .crumb-link {
        padding: 0 2px;
        border: none;
        background: none;
        color: inherit;
        font: inherit;
        cursor: pointer;
        text-decoration: underline;
      }
      .crumb-current {
        font-weight: 500;
      }
      .crumb-separator {
        width: 18px;
        height: 18px;
        font-size: 18px;
        line-height: 18px;
        opacity: 0.6;
      }
      .rule-summary {
        display: flex;
        align-items: center;
        gap: 8px;
      }
      .chip {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        padding: 2px 8px;
        border-radius: 12px;
        font-size: 13px;
        line-height: 1;
      }
      .chip mat-icon {
        width: 16px;
        height: 16px;
        font-size: 16px;
        line-height: 16px;
      }
      .chip.severity-error {
        background-color: rgba(211, 47, 47, 0.15);
        color: #b71c1c;
      }
      .chip.severity-warning {
        background-color: rgba(245, 124, 0, 0.15);
        color: #b26a00;
      }
      .chip.unsaved-changes {
        margin-right: 8px;
        background-color: rgba(245, 124, 0, 0.15);
        color: #b26a00;
      }
      .chip.severity-info {
        background-color: rgba(25, 118, 210, 0.15);
        color: #0d47a1;
      }
    `,
  ],
})
export class BaseEntityStatusbarComponent implements OnInit {
  store!: BaseEntityStoreApi<BaseEntity>;
  entityDescriptor = input.required<BaseEntityDescriptor>();
  entityTitle: Signal<string> = computed<string>(() => this.entityBreadcrumb.titleOf(this.entityDescriptor()));
  crumbs: Signal<EntityCrumb[]> = computed<EntityCrumb[]>(() => this.statusbar.breadcrumb().crumbs(this.entityDescriptor()));
  /** The context objects lead the breadcrumb — unless the shell shows them in a status bar of its own. */
  showsContexts: Signal<boolean> = computed(() => this.statusbar.breadcrumb().contexts().length > 0 && !this.workingContext.statusbarHostedByShell());
  // More than one crumb means an embedded form is open, which is a record by itself — the own store's
  // selection, the only thing to go by otherwise, belongs to the outermost entity.
  isVisible: Signal<boolean> = computed(
    () => this.showsContexts() || this.crumbs().length > 1 || (this.store != null && (this.store.currentEntity() !== undefined || this.store.selectedEntities().length === 1)),
  );

  private readonly statusbar = inject(BaseEntityStatusbarService);
  private readonly entityBreadcrumb = inject(EntityBreadcrumbService);
  private readonly workingContext = inject(WorkingContextService);
  private readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly violationsStore = inject(RuleViolationsSingletonStore);
  readonly hasUnsavedChanges = inject(UnsavedChangesRegistry).hasUnsavedChanges;
  errorCount = this.violationsStore.errorCount;
  warningCount = this.violationsStore.warningCount;
  infoCount = this.violationsStore.infoCount;
  /** The violations of the form the user is actually on, which at depth is the deepest crumb's. */
  showViolationSummary: Signal<boolean> = computed(
    () => this.violationsStore.entityName() === (this.crumbs().at(-1)?.entityName ?? this.entityDescriptor().entityName) && this.violationsStore.hasViolations(),
  );

  // region Angular lifecycle hooks
  ngOnInit(): void {
    this.store = this.entityDescriptor().store as BaseEntityStoreApi<BaseEntity>;
  }

  // endregion

  // region event handling methods
  async onNavigateToCrumb(index: number): Promise<void> {
    await this.formNavigator.navigateToBreadcrumbLevel(this.crumbs()[index].levelIndex);
  }

  // endregion
}
