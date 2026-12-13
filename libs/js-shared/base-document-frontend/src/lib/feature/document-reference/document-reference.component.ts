import { Component } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { MatButton, MatIconButton } from '@angular/material/button';
import { MatFormField, MatLabel, MatSuffix } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatInput } from '@angular/material/input';
import { ForeignKeyComponent } from '@processpuzzle/base-entity';
import { Document } from '../../domain/base-document';

/** A document reference keeps its field label instead of replacing it with the generic target name. */
@Component({
  selector: 'base-document-reference',
  standalone: true,
  template: `
    @if (config().visible) {
      <div class="document-reference-control" [formGroup]="formGroup">
        <mat-form-field class="document-reference-field">
          <mat-label>{{ foreignKeyLabel() }}</mat-label>
          <input matInput [value]="foreignKeyDisplayName()" [disabled]="config().disabled" readonly />
          @if (hasForeignKeyValue()) {
            <button type="button" mat-icon-button matSuffix (click)="navigateToRelated()" aria-label="Related document">
              <mat-icon>description</mat-icon>
            </button>
          }
        </mat-form-field>
        @if (!config().disabled) {
          <button type="button" class="document-reference-select-button" mat-button [title]="selectEntityTitle()" [attr.aria-label]="selectEntityTitle()" (click)="navigateToRelatedList()">
            <mat-icon>add</mat-icon>
            {{ selectEntityTitle() }}
          </button>
        }
        <input type="hidden" [formControlName]="config().attrName" />
      </div>
    }
  `,
  styles: [
    `
      .document-reference-control {
        display: inline-flex;
        flex-direction: column;
        align-items: stretch;
        width: 100%;
      }

      .document-reference-field {
        width: 100%;
      }

      .document-reference-select-button {
        align-self: flex-start;
      }
    `,
  ],
  imports: [MatButton, MatIconButton, MatIcon, MatLabel, MatFormField, MatInput, MatSuffix, ReactiveFormsModule],
})
export class DocumentReferenceComponent extends ForeignKeyComponent<Document> {
  override foreignKeyLabel(): string {
    return this.config().label;
  }
}