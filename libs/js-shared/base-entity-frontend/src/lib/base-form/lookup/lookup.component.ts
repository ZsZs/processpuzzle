import { Component, computed, DestroyRef, effect, inject, OnInit, signal } from '@angular/core';
import { BaseFormControlComponent } from '../base-form-control.component';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatFormField, MatLabel, MatSuffix } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { BaseEntity } from '../../base-entity/base-entity';
import { LookupTable } from './lookup-table';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatIcon } from '@angular/material/icon';
import { MatIconButton } from '@angular/material/button';
import { EntityLabelPipe } from '../../i18n/entity-label.pipe';
import { asOfDay } from '../as-of-day';
import { injectActiveLang } from '@processpuzzle/util';
import { countryName } from '../address/countries';

interface LookupStore {
  entities?: () => LookupTable[];
  load?: (query: Record<string, unknown>) => unknown;
  loadById?: (id: string) => LookupTable | undefined;
}

@Component({
  selector: 'lookup-control',
  standalone: true,
  template: `
    @if (config().visible) {
      <div class="row" [formGroup]="formGroup">
        <mat-form-field>
          <mat-label>{{ config().i18nKey() | ppLabel: config().label }}</mat-label>
          <input type="text" matInput [formControl]="displayControl" [matAutocomplete]="lookupOptions" />
          <button type="button" mat-icon-button matSuffix [disabled]="!canNavigateToRelated()" (click)="navigateToRelated()" aria-label="Related entity">
            <mat-icon>link</mat-icon>
          </button>
          <mat-autocomplete
            #lookupOptions="matAutocomplete"
            [autoActiveFirstOption]="true"
            (optionSelected)="selectLookupItem($any($event).option.value)"
            (closed)="restoreSelectedValue()"
          >
            @for (lookupItem of filteredLookupItems(); track lookupKeyOf(lookupItem)) {
              <mat-option [value]="lookupKeyOf(lookupItem)">{{ lookupDisplayValue(lookupItem) }}</mat-option>
            }
          </mat-autocomplete>
        </mat-form-field>
        <input type="hidden" [formControlName]="config().attrName" />
      </div>
    }
  `,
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
  imports: [ReactiveFormsModule, MatLabel, MatFormField, MatInput, MatAutocompleteModule, MatIconButton, MatIcon, MatSuffix, EntityLabelPipe],
})
export class LookupComponent<Entity extends BaseEntity> extends BaseFormControlComponent<Entity> implements OnInit {
  readonly displayControl = new FormControl<string>('', { nonNullable: true });
  readonly filterText = signal('');
  private readonly destroyRef = inject(DestroyRef);
  private readonly activeLang = injectActiveLang();

  private readonly lookupStore = computed<LookupStore | undefined>(() => this.descriptorRegistry.getStore<LookupStore>(this.config().linkedEntityType));
  readonly lookupItems = computed<LookupTable[]>(() => this.lookupStore()?.entities?.() ?? []);
  readonly filteredLookupItems = computed<LookupTable[]>(() => {
    const filterText = this.filterText().trim().toLocaleLowerCase();
    const lookupItems = this.lookupItems();
    if (!filterText) {
      return lookupItems;
    }

    return lookupItems.filter((lookupItem) => this.lookupFilterValue(lookupItem).includes(filterText));
  });

  constructor() {
    super();
    effect(() => {
      const disabled = this.config().disabled;
      if (disabled && this.displayControl.enabled) {
        this.displayControl.disable({ emitEvent: false });
      } else if (!disabled && this.displayControl.disabled) {
        this.displayControl.enable({ emitEvent: false });
      }

      const selectedItem = this.selectedLookupItem();
      const displayValue = selectedItem ? this.lookupDisplayValue(selectedItem) : this.lookupKey();
      if (displayValue !== this.displayControl.value) {
        this.displayControl.setValue(displayValue, { emitEvent: false });
      }
      this.filterText.set(displayValue);
    });
  }

  ngOnInit(): void {
    this.loadLookupTable();
    // A lookup whose day is another attribute of the record reloads when that day changes: the rates valid then differ.
    const asOfAttribute = this.config().asOfAttribute;
    if (asOfAttribute) {
      this.formGroup?.get(asOfAttribute)?.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.loadLookupTable());
    }
    this.displayControl.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((displayValue) => {
      this.filterText.set(displayValue ?? '');
      if (displayValue === '') {
        this.setLookupKey('');
      }
    });
  }

  selectLookupItem(selectedValue: unknown): void {
    let key = '';
    if (typeof selectedValue === 'string') {
      key = selectedValue;
    } else if (typeof selectedValue === 'number' || typeof selectedValue === 'boolean' || typeof selectedValue === 'bigint') {
      key = String(selectedValue);
    }
    this.setLookupKey(key);
    this.restoreSelectedValue();
  }

  restoreSelectedValue(): void {
    const selectedItem = this.selectedLookupItem();
    const displayValue = selectedItem ? this.lookupDisplayValue(selectedItem) : this.lookupKey();
    this.displayControl.setValue(displayValue, { emitEvent: false });
    this.filterText.set(displayValue);
  }

  navigateToRelated(): void {
    const relatedEntityId = this.selectedLookupItem()?.id ?? this.lookupKey();
    if (!relatedEntityId) {
      return;
    }

    this.formNavigator.navigateToRelated(this.linkedEntityName(), relatedEntityId, this.formNavigator.determineCurrentUrl());
  }

  canNavigateToRelated(): boolean {
    return !!(this.selectedLookupItem()?.id ?? this.lookupKey());
  }

  lookupDisplayValue(lookupItem: LookupTable): string {
    const key = this.lookupKeyOf(lookupItem);
    if (this.isCountryLookup()) return countryName(key, this.activeLang());
    return lookupItem.value === undefined || lookupItem.value === null ? key : String(lookupItem.value);
  }

  private selectedLookupItem(): LookupTable | undefined {
    const lookupKey = this.lookupKey();
    if (!lookupKey) {
      return undefined;
    }

    return this.lookupItems().find((lookupItem) => this.lookupKeyOf(lookupItem) === lookupKey || lookupItem.id === lookupKey) ?? this.lookupStore()?.loadById?.(lookupKey);
  }

  private lookupKey(): string {
    const controlValue = this.formGroup?.get(this.config().attrName)?.value;
    const value = controlValue ?? this.value();
    return value === undefined || value === null ? '' : String(value);
  }

  private setLookupKey(lookupKey: string): void {
    const attrName = this.config().attrName;
    const control = this.formGroup.get(attrName);
    if (!control) {
      return;
    }

    control.setValue(lookupKey);
    control.markAsDirty();
    control.markAsTouched();
    Reflect.set(this.entity() as Record<string, unknown>, attrName, lookupKey);
    this.formGroup.markAsDirty();
    this.formGroup.markAsTouched();
  }

  private lookupFilterValue(lookupItem: LookupTable): string {
    return [this.lookupKeyOf(lookupItem), this.lookupDisplayValue(lookupItem), lookupItem.description]
      .filter((value): value is string => value !== undefined && value !== null)
      .map((value) => String(value).toLocaleLowerCase())
      .join(' ');
  }

  lookupKeyOf(lookupItem: LookupTable): string {
    const key = lookupItem.key ?? lookupItem.code ?? lookupItem.id;
    return key === undefined || key === null ? '' : String(key);
  }

  private isCountryLookup(): boolean {
    return (
      this.descriptorRegistry.getDescriptor(this.config().linkedEntityType)?.recordsTransferCode === 'country' ||
      this.config().linkedEntityType?.toLocaleLowerCase() === 'country'
    );
  }

  private loadLookupTable(): void {
    const lookupStore = this.lookupStore();
    if (!lookupStore?.load) {
      return;
    }

    const asOf = asOfDay(this.config().asOfAttribute, this.formGroup);
    lookupStore.load({ allPages: true, ...(asOf ? { asOf } : {}) });
  }
}
