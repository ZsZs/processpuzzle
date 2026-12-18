import { TestBed } from '@angular/core/testing';
import { MODULE_ASSET_CONTEXT } from '@processpuzzle/util';
import { of } from 'rxjs';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { FormControlType } from '../../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../../base-entity/base-entity-attr.descriptor';
import { TestEntity } from '../../test-entity';
import { setupFormControlTest } from '../../../test-setup';
import { StaticImageComponent } from './static-image.component';

function makeConfig(): BaseEntityAttrDescriptor {
  return new BaseEntityAttrDescriptor('image', FormControlType.STATIC_IMAGE, 'Image');
}

async function setupStaticImageComponent(image: string | null, providers: Parameters<typeof setupFormControlTest>[3] = []) {
  const entity = new TestEntity('1', 'test');
  Reflect.set(entity, 'image', image);
  return setupFormControlTest(StaticImageComponent, makeConfig(), entity, providers);
}

describe('StaticImageComponent', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('previews module assets through the authenticated module asset context', async () => {
    const NativeURL = globalThis.URL;
    const createObjectURL = vi.fn(() => 'blob:field-mark');
    vi.stubGlobal('URL', Object.assign(class extends NativeURL {}, { createObjectURL, revokeObjectURL: vi.fn() }));
    const assets = { blob: vi.fn(() => of(new Blob(['<svg/>'], { type: 'image/svg+xml' }))) };

    const { fixture } = await setupStaticImageComponent('module:field-marks/windward.svg', [{ provide: MODULE_ASSET_CONTEXT, useValue: assets }]);
    TestBed.flushEffects();
    fixture.detectChanges();

    expect(assets.blob).toHaveBeenCalledWith('field-marks/windward.svg');
    expect(createObjectURL).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.querySelector('.static-image-preview').getAttribute('src')).toBe('blob:field-mark');
    expect(fixture.nativeElement.querySelector('input')).toBeNull();
  });

  it('previews relative image URLs without exposing an editor', async () => {
    const { fixture } = await setupStaticImageComponent('/assets/marks/windward.svg');
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.static-image-preview').getAttribute('src')).toBe('/assets/marks/windward.svg');
    expect(fixture.nativeElement.querySelector('input')).toBeNull();
  });

  it('does not render a preview for unsupported URL schemes', async () => {
    const { fixture } = await setupStaticImageComponent('javascript:alert(1)');
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.static-image-preview')).toBeNull();
  });
});