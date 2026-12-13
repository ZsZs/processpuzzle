import { Component, inject, OnInit, signal } from '@angular/core';
import { BaseFormControlComponent } from '../base-form-control.component';
import { BaseEntity, PersistedEntity } from '../../base-entity/base-entity';
import { MatFormField, MatLabel, MatPrefix, MatSuffix } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { ReactiveFormsModule } from '@angular/forms';
import { MatIcon } from '@angular/material/icon';
import { MatButton, MatIconButton } from '@angular/material/button';
import { NavigatorCommand } from '../../base-form-navigator/navigation-payload';
import { asOfDay } from '../as-of-day';
import { ForeignKeyLabels } from './foreign-key-labels';
import { EntityLabelPipe } from '../../i18n/entity-label.pipe';

@Component({
  selector: 'base-foreign-key',
  standalone: true,
  template: `
    @if (config().visible) {
      <div class="row" [formGroup]="formGroup" (focusin)="hasFocus.set(true)" (focusout)="onFocusOut($event)">
        <div class="foreign-key-control">
          <mat-form-field class="foreign-key-field">
            <mat-label>{{ config().linkedEntityLabel ? (config().i18nKey() | ppLabel: (config().linkedEntityLabel ?? '')) : foreignKeyLabel() }}</mat-label>
            @if (config().linkedEntityIcon) {
              <mat-icon matPrefix aria-hidden="true">{{ config().linkedEntityIcon }}</mat-icon>
            }
            <input matInput [value]="foreignKeyDisplayName()" [disabled]="config().disabled" readonly />
            @if (hasForeignKeyValue()) {
              <button type="button" mat-icon-button matSuffix (click)="navigateToRelated()" aria-label="Related entity">
                <mat-icon>link</mat-icon>
              </button>
            }
          </mat-form-field>
          @if (showSelectEntityButton()) {
            <div class="foreign-key-select-row">
              <button type="button" class="foreign-key-select-button" mat-button [title]="selectEntityTitle()" [attr.aria-label]="selectEntityTitle()" (click)="navigateToRelatedList()">
                <mat-icon>add</mat-icon>
                {{ selectEntityTitle() }}
              </button>
            </div>
          }
        </div>
        <input type="hidden" [formControlName]="config().attrName" />
      </div>
    }
  `,
  styles: [
    `
      .foreign-key-control {
        display: inline-flex;
        flex-direction: column;
        align-items: stretch;
        width: 100%;
      }

      .foreign-key-field {
        width: 100%;
      }

      .foreign-key-select-row {
        display: flex;
        min-height: 28px;
        margin-top: -18px;
        padding: 0 12px 0 16px;
        justify-content: flex-start;
      }

      .foreign-key-select-button {
        height: 28px;
        min-width: max-content;
        padding: 0 8px;
        line-height: 28px;
        white-space: nowrap;
      }

      .foreign-key-select-button mat-icon {
        width: 18px;
        height: 18px;
        margin-right: 4px;
        font-size: 18px;
        line-height: 18px;
      }

      :host .foreign-key-field .mdc-notched-outline,
      :host .foreign-key-field .mdc-notched-outline * {
        pointer-events: none;
      }
    `,
  ],
  imports: [MatButton, MatIconButton, MatIcon, MatLabel, MatFormField, MatInput, MatPrefix, MatSuffix, ReactiveFormsModule, EntityLabelPipe],
})
export class ForeignKeyComponent<Entity extends BaseEntity> extends BaseFormControlComponent<Entity> implements OnInit {
  hasFocus = signal(false);
  private readonly selectedEntity = signal<PersistedEntity<BaseEntity> | undefined>(undefined);
  private readonly labels = inject(ForeignKeyLabels);

  ngOnInit(): void {
    this.addSelectedComponentFromNavigatorResponse();
  }

  // region event handling methods
  onFocusOut(event: FocusEvent): void {
    const currentTarget = event.currentTarget as HTMLElement | null;
    const relatedTarget = event.relatedTarget as Node | null;
    this.hasFocus.set(!!currentTarget && !!relatedTarget && currentTarget.contains(relatedTarget));
  }

  navigateToRelated() {
    this.formNavigator.navigateToRelated(this.linkedEntityName(), this.foreignKeyId(), this.formNavigator.determineCurrentUrl());
  }

  navigateToRelatedList(): void {
    if (this.config().disabled) {
      return;
    }

    this.formNavigator.beginRoundTrip();
    this.formNavigator.navigateToRelatedList(this.linkedEntityName(), this.formNavigator.determineCurrentUrl(), {
      command: NavigatorCommand.SELECT_OR_CREATE,
      attrName: this.config().attrName,
      asOf: asOfDay(this.config().asOfAttribute, this.formGroup),
    });
  }
  // endregion

  selectEntityTitle(): string {
    return 'Select ' + this.linkedEntityName();
  }

  foreignKeyLabel(): string {
    return this.linkedEntityName();
  }

  showSelectEntityButton(): boolean {
    return !this.config().disabled && this.hasFocus();
  }

  hasForeignKeyValue(): boolean {
    return this.foreignKeyId() !== '';
  }

  foreignKeyDisplayName(): string {
    const snapshot = (this.entity() as Record<string, unknown>)[`${this.config().attrName}$snapshot`] as Record<string, unknown> | undefined;
    return this.labels.labelOf(this.config().linkedEntityType, this.foreignKeyId(), this.selectedEntity(), snapshot);
  }

  private addSelectedComponentFromNavigatorResponse(): void {
    if (this.config().disabled) {
      return;
    }

    const responsePayload = this.formNavigator.popResponsePayload(this.config().attrName);
    if (responsePayload?.command !== NavigatorCommand.SELECT_OR_CREATE) {
      return;
    }

    const selectedEntity = responsePayload?.payload as PersistedEntity<BaseEntity> | undefined;
    const selectedEntityId = selectedEntity?.id;
    if (!selectedEntityId) {
      return;
    }

    this.selectedEntity.set(selectedEntity);
    const attrName = this.config().attrName;
    const entity = this.entity() as Record<string, unknown>;
    entity[attrName] = selectedEntityId;

    const control = this.formGroup.get(attrName);
    if (!control) {
      return;
    }

    control.setValue(selectedEntityId);
    control.markAsDirty();
    control.markAsTouched();
    this.formGroup.markAsDirty();
    this.formGroup.markAsTouched();
  }

  private foreignKeyId(): string {
    const attrName = this.config().attrName;
    const controlValue = this.formGroup?.get(attrName)?.value;
    const value = controlValue ?? this.value();
    return value === undefined || value === null ? '' : String(value);
  }
}
