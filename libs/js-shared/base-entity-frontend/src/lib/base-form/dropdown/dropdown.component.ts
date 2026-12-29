import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { BaseFormControlComponent } from '../base-form-control.component';
import { ReactiveFormsModule } from '@angular/forms';
import { MatFormField, MatLabel } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { BaseEntity } from '../../base-entity/base-entity';
import { EntityLabelPipe } from '../../i18n/entity-label.pipe';
import { offeredValues, suggestionsFor, TAG_SUGGESTION_SOURCES } from '../tags/tag-suggestions';

/**
 * A single value picked from a list. The list is the attribute's own selectables, plus — when the attribute names a
 * `suggestionSource` (the descriptor's `tagSuggestions`) — the values that source supplies, each once. A source that
 * fails or answers empty leaves the list to the selectables alone, so the dropdown never blocks the form.
 */
@Component({
  selector: 'base-dropdown',
  standalone: true,
  templateUrl: './dropdown.component.html',
  imports: [ReactiveFormsModule, MatLabel, MatFormField, MatSelectModule, EntityLabelPipe],
  styles: [
    `
      :host {
        display: block;
      }
      mat-form-field {
        width: 100%;
      }
    `,
  ],
})
export class DropdownComponent<Entity extends BaseEntity> extends BaseFormControlComponent<Entity> implements OnInit {
  private readonly sources = inject(TAG_SUGGESTION_SOURCES, { optional: true }) ?? [];
  private readonly destroyRef = inject(DestroyRef);
  private readonly suggested = signal<readonly string[]>([]);

  ngOnInit(): void {
    suggestionsFor(this.sources, this.config().tagSuggestions)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((values) => this.suggested.set(values));
  }

  /** The options to offer: the selectables, then the suggested values not already among them. */
  options(): string[] {
    return offeredValues(this.config().getSelectables() ?? [], this.suggested());
  }
}
