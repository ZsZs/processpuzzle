import { Component } from '@angular/core';
import { NgClass, NgStyle } from '@angular/common';
import { moduleAssetUrl } from '@processpuzzle/util';
import { BaseEntity } from '../../base-entity/base-entity';
import { BaseFormControlComponent } from '../base-form-control.component';
import { EntityLabelPipe } from '../../i18n/entity-label.pipe';

function staticImageReferenceOf(value: unknown): string | undefined {
  if (typeof value !== 'string') return undefined;
  const reference = value.trim();
  if (!reference) return undefined;
  if (reference.startsWith('module:') || reference.startsWith('app:') || /^https?:\/\//i.test(reference)) return reference;
  if (/^[a-z][a-z\d+.-]*:/i.test(reference) || reference.startsWith('//')) return undefined;
  return reference;
}

@Component({
  selector: 'base-static-image',
  standalone: true,
  imports: [NgClass, NgStyle, EntityLabelPipe],
  template: `
    @if (config().visible) {
      <div class="row">
        <fieldset class="base-entity-form-field" [ngClass]="config().styleClass" [ngStyle]="config().style">
          <legend [ngClass]="config().labelClass">{{ config().i18nKey() | ppLabel: config().label }}</legend>
          @if (imageUrl(); as url) {
            <img class="static-image-preview" [src]="url" [alt]="config().label ?? config().attrName" />
          }
        </fieldset>
      </div>
    }
  `,
  styleUrls: ['../base-entity-form.css'],
  styles: [
    `
      .static-image-preview {
        display: block;
        max-width: 240px;
        max-height: 160px;
        margin-top: 8px;
        object-fit: contain;
      }
    `,
  ],
})
export class StaticImageComponent<Entity extends BaseEntity> extends BaseFormControlComponent<Entity> {
  readonly imageUrl = moduleAssetUrl(() => staticImageReferenceOf(this.value()));
}