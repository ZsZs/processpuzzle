import { FlexBoxComponent } from './flex-box.component';
import { TestEntity } from '../../test-entity';
import { FlexboxDescriptor, FlexDirection } from '../../base-entity/flexboxDescriptor';
import { setupFormControlTest } from '../../../test-setup';
import { describe, expect, it } from 'vitest';
import { BreakpointObserver } from '@angular/cdk/layout';
import { DeviceTypes, MockBreakpointObserver } from '@processpuzzle/test-util';
import { LayoutService } from '@processpuzzle/util';
import { TestBed } from '@angular/core/testing';

describe('FlexControlComponent', () => {
  const flexBoxConfig = new FlexboxDescriptor([], FlexDirection.CONTAINER);
  const testEntity: TestEntity = new TestEntity('1', 'dropdown', undefined, true);

  it('should create', async () => {
    const { containerComponent, component } = await setupFormControlTest(FlexBoxComponent, flexBoxConfig, testEntity, [
      LayoutService,
      { provide: BreakpointObserver, useClass: MockBreakpointObserver },
    ]);
    expect(containerComponent).toBeTruthy();
    expect(component).toBeTruthy();
    expect((component as FlexBoxComponent<TestEntity>).flexBoxHost).toBeTruthy();
  });

  it('stacks rows on handsets and restores them on wider layouts', async () => {
    const row = new FlexboxDescriptor([], FlexDirection.ROW);
    const { fixture, component } = await setupFormControlTest(FlexBoxComponent, row, testEntity, [
      LayoutService,
      { provide: BreakpointObserver, useClass: MockBreakpointObserver },
    ]);
    const breakpointObserver = TestBed.inject(BreakpointObserver) as unknown as MockBreakpointObserver;
    const flexBox = component as FlexBoxComponent<TestEntity>;
    const rowContainer = fixture.nativeElement.querySelector('.flex-box-container-rows') as HTMLDivElement;

    expect(flexBox.flexBoxClass()).toBe('flex-box-container-rows');

    breakpointObserver.resize(599, DeviceTypes.HANDSET);
    fixture.detectChanges();
    expect(flexBox.flexBoxClass()).toBe('flex-box-container-rows flex-box-container-rows-stacked');
    expect(rowContainer.classList.contains('flex-box-container-rows-stacked')).toBe(true);

    breakpointObserver.resize(1280, DeviceTypes.WEB);
    fixture.detectChanges();
    expect(flexBox.flexBoxClass()).toBe('flex-box-container-rows');
    expect(rowContainer.classList.contains('flex-box-container-rows-stacked')).toBe(false);
  });

  it('keeps columns vertical on handsets', async () => {
    const column = new FlexboxDescriptor([], FlexDirection.COLUMN);
    const { component } = await setupFormControlTest(FlexBoxComponent, column, testEntity, [
      LayoutService,
      { provide: BreakpointObserver, useClass: MockBreakpointObserver },
    ]);
    const breakpointObserver = TestBed.inject(BreakpointObserver) as unknown as MockBreakpointObserver;
    breakpointObserver.resize(599, DeviceTypes.HANDSET);

    expect((component as FlexBoxComponent<TestEntity>).flexBoxClass()).toBe('flex-box-container-columns');
  });
});
