import type { Type } from '@angular/core';
import { AbstractAttrDescriptor, FormControlType } from './abstact-attr.descriptor';
import type { DateFormat } from './date-format';
import type { Multiplicity } from './multiplicity';
import type { AiAssistConfig } from '../base-form/ai-assist/ai-assist';
import type { MapProvider } from '../base-form/address/address-map';

export type Selectable = { key: string; value: unknown };
export type SelectablesInput = Array<Selectable> | (() => Array<Selectable>);

/** How a property's value is edited: free text when absent, or one of these editors. */
export type ValueEditor = 'color';

/** One property `ADDITIONAL_PROPERTIES` offers: its key, a readable name, and optionally the values it may take. */
export interface AllowedProperty {
  key: string;
  /** Shown beside the key in the list; the key alone when absent. */
  label?: string;
  /** The values to pick from; free text when absent or empty. */
  values?: string[];
  /** The editor for the value when it is not picked from {@link values}; a plain text field when absent. */
  valueEditor?: ValueEditor;
}

export class BaseEntityAttrDescriptor extends AbstractAttrDescriptor {
  description?: string;
  styleClass? = '';
  labelClass?: string = '';
  format?: string;
  /**
   * `DATE` only: the named style the value is shown and edited in, rendered in the active language. Absent
   * styles fall back to the defaults of `effectiveDateFormat`; a `timeStyle` other than `none` adds a time
   * field and makes the value an instant rather than a calendar day.
   */
  dateFormat?: DateFormat;
  isLinkToDetails?: boolean;
  selectables?: SelectablesInput;
  /**
   * `ADDITIONAL_PROPERTIES` only: the properties a user may add. With it the key is picked from a list rather than
   * typed, and a property that names `values` has its value picked too. Without it the control stays an open
   * key/value editor. The list guides; it does not validate — the backend still decides what it accepts.
   */
  allowedProperties?: AllowedProperty[];
  /**
   * `TAGS` only: the key of the `TAG_SUGGESTION_SOURCES` entry that supplies values to pick from. The control
   * still accepts free text; values the source does not know are marked as new.
   */
  tagSuggestions?: string;
  visible = true;
  showThumbnail?: boolean = true;
  /**
   * `AVATAR` only: the icon name (e.g. `'person'`, `'sailing'`) or image URL shown as placeholder before an image is uploaded.
   * If omitted, defaults to `'person'`.
   */
  defaultAvatar?: string;
  /**
   * `ADDRESS` only: show the address on a map, with editable coordinates derived from the address. Off by
   * default — geocoding asks a third-party service, which an attribute has to opt into.
   */
  showMap?: boolean;
  /** `ADDRESS` only: who draws the map when {@link showMap} is set; OpenStreetMap when absent. */
  mapProvider?: MapProvider;
  /**
   * `ADDRESS` only: the ISO 3166-1 alpha-2 code a new address starts with. When absent, the country of the
   * browser's locale, if it names one.
   */
  defaultCountry?: string;
  /**
   * `QUANTITY` only: the quantity kind (`MASS`, `LENGTH` …) whose units the control offers when
   * {@link allowedUnits} names none. With neither, every unit of the catalog, grouped by kind.
   */
  quantityKind?: string;
  /** `QUANTITY` and `DIMENSIONS`: the unit codes to offer; every unit of the kind when absent or empty. */
  allowedUnits?: string[];
  /** `QUANTITY` and `DIMENSIONS`: the unit a new value starts in; the kind's base unit when absent. */
  defaultUnit?: string;
  /**
   * `QUANTITY` and `DIMENSIONS`: the most decimal places an amount may have, and the places a unit conversion
   * is rounded to. A conversion keeps six places when absent; typed amounts are then unrestricted.
   */
  scale?: number;
  /** `MONEY` only: the ISO 4217 codes to offer; every currency of the catalog when absent or empty. */
  allowedCurrencies?: string[];
  /** `MONEY` only: the currency a new amount starts in; the first allowed one when absent. */
  defaultCurrency?: string;
  /** `DIMENSIONS` only: 2 (width × height, the default) or 3 (width × height × depth). */
  dimensionCount?: 2 | 3;
  hideInTable?: boolean = false;
  /**
   * The list column hugs its content instead of sharing the space left over. Meant for short values — an id,
   * a status, a date. A hugging cell never grows past 60% of the table's width; longer content is cut off
   * with an ellipsis. Columns that are not autosized fill the remaining width and wrap.
   */
  autosizeColumn?: boolean = false;
  isHeading?: boolean;
  placeholder?: string;
  lines?: number;
  /**
   * `TEXTAREA` only: lets the platform's AI write this value from a description held in another attribute. A button
   * beside the field then fills it, when an application provides the `AI_ASSIST_CLIENT` and the task is available.
   */
  aiAssist?: AiAssistConfig;
  options: { inputType: 'text' };
  required = false;
  /** Child attribute descriptors for nested forms (`EMBEDDED_OBJECT`, `EMBEDDED_LIST`). */
  childDescriptors?: AbstractAttrDescriptor[];
  /** `EMBEDDED_LIST` only: the attribute whose value titles a collapsed row. */
  rowLabelAttr?: string;
  /**
   * Regular-expression source the value has to match, applied as `Validators.pattern` and anchored by
   * Angular at both ends.
   *
   * For a field the backend constrains beyond "not empty" — a URL slug, a locale tag, an identifier — so the
   * form rejects it where the user typed it rather than letting the save come back a 400 with a message from
   * the server's validation locale. Write the source without delimiters, exactly as the contract's `pattern`
   * gives it: `'^[a-z0-9]+(-[a-z0-9]+)*$'`.
   */
  pattern?: string;
  referenceIdField?: string = 'id';
  /** `EMBEDDED_COMPONENTS` only: a legacy key used while older rows have no stable `id` yet. */
  referenceIdFieldFallback?: string;
  /**
   * `EMBEDDED_COMPONENTS` only: the rows' order means something — widgets render in it, nav items are listed
   * in it — so the list lets the user reorder them. The order is the array's, so it needs nothing from the
   * backend beyond keeping the array as sent.
   */
  ordered = false;
  /**
   * How many values the attribute holds — see {@link Multiplicity}. Absent means a single value. Only
   * `ARTIFACT` acts on it today: with an upper bound above 1 the value is an array and uploads append.
   * Counts are not validated; `required` stays a separate flag.
   */
  multiplicity?: Multiplicity;
  /** The upper bound of the `x` multiplicities (`0..x`, `1..x`); ignored for the others. */
  maxOccurs?: number;
  /**
   * The control of a {@link FormControlType.CUSTOM} attribute: a `BaseFormControlComponent` subclass the form
   * builder creates like any built-in control. Typed loosely because the base class is generic over the entity
   * and lives in the form layer, which this descriptor must not import.
   */
  component?: Type<unknown>;
  private _label?: string;
  private _linkedEntityType?: string;
  private _linkedEntityLabel?: string;
  /** `FOREIGN_KEY` only: the Material icon shown beside the linked entity's label. */
  linkedEntityIcon?: string;
  private _asOfAttribute?: string;

  constructor(attrName: string, formControlType: FormControlType, label?: string, selectables?: SelectablesInput, isLinkToDetails?: boolean, options?: object) {
    super(attrName, formControlType);
    this._label = label;
    this.selectables = selectables;
    this.isLinkToDetails = isLinkToDetails;
    this.options = { inputType: 'text', ...options };
    // A comment history is not a table cell; a descriptor that wants the count in its list says so.
    if (formControlType === FormControlType.COMMENTS) this.hideInTable = true;
    if (options && 'defaultAvatar' in options && typeof options.defaultAvatar === 'string') {
      this.defaultAvatar = options.defaultAvatar;
    }
  }

  getSelectables(): Array<Selectable> | undefined {
    if (this.selectables === undefined) return undefined;
    return typeof this.selectables === 'function' ? this.selectables() : this.selectables;
  }

  // region properties
  get label(): string {
    return this._label ? this._label : this.attrName;
  }

  set label(label: string) {
    this._label = label;
  }

  get linkedEntityType(): string | undefined {
    return this._linkedEntityType;
  }

  set linkedEntityType(linkedEntityType: string | undefined) {
    this._linkedEntityType = linkedEntityType;
  }

  /**
   * `FOREIGN_KEY` only: the label shown instead of the linked type's name. Translated under this attribute's own key
   * ({@link i18nKey}) when the translations have one; this text is the fallback. Undefined: the linked type's name.
   */
  get linkedEntityLabel(): string | undefined {
    return this._linkedEntityLabel;
  }

  set linkedEntityLabel(linkedEntityLabel: string | undefined) {
    this._linkedEntityLabel = linkedEntityLabel;
  }

  /** Code of a DATE attribute of the same record whose value is the day a picked record must be valid on; undefined: today. */
  get asOfAttribute(): string | undefined {
    return this._asOfAttribute;
  }

  set asOfAttribute(asOfAttribute: string | undefined) {
    this._asOfAttribute = asOfAttribute;
  }

  // endregion
}
