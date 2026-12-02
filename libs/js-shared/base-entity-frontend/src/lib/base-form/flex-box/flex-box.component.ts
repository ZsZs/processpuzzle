import { Component, computed, inject, ViewChild } from '@angular/core';
import { BaseEntity } from '../../base-entity/base-entity';
import { BaseFormControlComponent } from '../base-form-control.component';
import { FlexBoxHostDirective } from './flex-box-host.directive';
import { FlexboxDescriptor, FlexDirection } from '../../base-entity/flexboxDescriptor';
import { NgClass, NgStyle } from '@angular/common';
import { LayoutService } from '@processpuzzle/util';

@Component({
  selector: 'flex-box',
  imports: [FlexBoxHostDirective, NgClass, NgStyle],
  templateUrl: './flex-box.component.html',
  styleUrls: ['./flex-box.component.scss'],
})
export class FlexBoxComponent<Entity extends BaseEntity> extends BaseFormControlComponent<Entity> {
  @ViewChild(FlexBoxHostDirective, { static: true, read: FlexBoxHostDirective }) flexBoxHost!: FlexBoxHostDirective;
  private readonly layoutService = inject(LayoutService);
  flexBoxClass = computed<string>(() => this.calculateFlexStyle((this.config() as unknown as FlexboxDescriptor).direction));

  // region protected, private helper methods
  private calculateFlexStyle(direction: FlexDirection): string {
    switch (direction) {
      case FlexDirection.CONTAINER:
        return 'flex-box-container';
      case FlexDirection.COLUMN:
        return 'flex-box-container-columns';
      case FlexDirection.ROW:
        return this.layoutService.isSmallDevice() ? 'flex-box-container-rows flex-box-container-rows-stacked' : 'flex-box-container-rows';
      default:
        throw new Error('Unknown flex direction');
    }
  }

  // endregion
}
