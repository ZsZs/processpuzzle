import { ANIMATION_MODULE_TYPE } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Subject, of } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { mock, type MockProxy } from 'vitest-mock-extended';
import { FormControlType } from '../../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../../base-entity/base-entity-attr.descriptor';
import { ObjectStoreService } from '../../object-store/object-store.service';
import { TestEntity } from '../../test-entity';
import { setupFormControlTest } from '../../../test-setup';
import { ArtifactComponent } from './artifact.component';
import { ArtifactImageViewerDialog } from './artifact-image-viewer.dialog';
import type { ArtifactAttr } from './artifact-attr';

function makeArtifact(overrides: Partial<ArtifactAttr> = {}): ArtifactAttr {
  return { bucket: 'bucket-1', objectId: 'oid-1', name: 'report.pdf', mimeType: 'application/pdf', ...overrides };
}

function makeConfig(): BaseEntityAttrDescriptor {
  return new BaseEntityAttrDescriptor('artifact', FormControlType.ARTIFACT, 'Attachment');
}

async function setupArtifactComponent(config: BaseEntityAttrDescriptor, entityArtifact: ArtifactAttr | null, dialog: MockProxy<MatDialog>, objectStore: MockProxy<ObjectStoreService>) {
  const entity = new TestEntity('1', 'name');
  Reflect.set(entity, 'artifact', entityArtifact);

  const harness = await setupFormControlTest(ArtifactComponent, config, entity, [
    { provide: MatDialog, useValue: dialog },
    { provide: ObjectStoreService, useValue: objectStore },
  ]);

  const component = harness.component as ArtifactComponent<TestEntity>;
  return { ...harness, component, entity };
}

describe('ArtifactComponent', () => {
  let dialog: MockProxy<MatDialog>;
  let objectStore: MockProxy<ObjectStoreService>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({ providers: [{ provide: ANIMATION_MODULE_TYPE, useValue: 'NoopAnimations' }] }).compileComponents();
    dialog = mock<MatDialog>();
    objectStore = mock<ObjectStoreService>();
    objectStore.getThumbnailUriByID.mockReturnValue(of(null));
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('artifact()', () => {
    it('returns the current form control value', async () => {
      const artifact = makeArtifact();
      const { component } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);

      expect(component.artifact()).toEqual(artifact);
    });

    it('returns null when the form control is empty', async () => {
      const { component } = await setupArtifactComponent(makeConfig(), null, dialog, objectStore);

      expect(component.artifact()).toBeNull();
    });
  });

  describe('openArtifact()', () => {
    it('opens the resolved uri in a new window', async () => {
      const artifact = makeArtifact();
      objectStore.getObjectUriByID.mockReturnValue(of({ uri: 'https://cdn.example/report.pdf' }));
      const windowOpen = vi.spyOn(window, 'open').mockReturnValue(null);
      const preventDefault = vi.fn();
      const { component } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);

      component.openArtifact({ preventDefault } as unknown as Event, artifact);

      expect(preventDefault).toHaveBeenCalled();
      expect(objectStore.getObjectUriByID).toHaveBeenCalledWith('bucket-1', 'oid-1');
      expect(windowOpen).toHaveBeenCalledWith('https://cdn.example/report.pdf', '_blank', 'noopener,noreferrer');
    });

    it('does not open a window when the resolved uri is empty', async () => {
      const artifact = makeArtifact();
      objectStore.getObjectUriByID.mockReturnValue(of({ uri: '' }));
      const windowOpen = vi.spyOn(window, 'open').mockReturnValue(null);
      const { component } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);

      component.openArtifact({ preventDefault: vi.fn() } as unknown as Event, artifact);

      expect(windowOpen).not.toHaveBeenCalled();
    });
  });

  describe('onArtifactUploaded()', () => {
    it('writes the uploaded artifact onto the form control and marks it dirty + touched', async () => {
      const { component } = await setupArtifactComponent(makeConfig(), null, dialog, objectStore);
      const uploaded = makeArtifact({ objectId: 'new-oid' });

      component.onArtifactUploaded(uploaded);

      const control = component.formGroup.get('artifact');
      expect(control?.value).toEqual(uploaded);
      expect(control?.dirty).toBe(true);
      expect(control?.touched).toBe(true);
    });

    it('does nothing when the descriptor is disabled', async () => {
      const config = makeConfig();
      config.disabled = true;
      const { component } = await setupArtifactComponent(config, null, dialog, objectStore);
      const before = component.formGroup.get('artifact')?.value;

      component.onArtifactUploaded(makeArtifact({ objectId: 'new-oid' }));

      expect(component.formGroup.get('artifact')?.value).toEqual(before);
      expect(component.formGroup.get('artifact')?.dirty).toBe(false);
    });
  });

  describe('deleteArtifact()', () => {
    it('does nothing when the descriptor is disabled', async () => {
      const config = makeConfig();
      config.disabled = true;
      const { component } = await setupArtifactComponent(config, makeArtifact(), dialog, objectStore);

      component.deleteArtifact();

      expect(dialog.open).not.toHaveBeenCalled();
    });

    it('does nothing when there is no artifact to delete', async () => {
      const { component } = await setupArtifactComponent(makeConfig(), null, dialog, objectStore);

      component.deleteArtifact();

      expect(dialog.open).not.toHaveBeenCalled();
    });

    it('opens the confirmation dialog but leaves the artifact intact when the user cancels', async () => {
      const artifact = makeArtifact();
      dialog.open.mockReturnValue({ afterClosed: () => of(false) } as never);
      const { component } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);

      component.deleteArtifact();

      expect(dialog.open).toHaveBeenCalled();
      const data = dialog.open.mock.calls[0][1]?.data as { contentParams?: { artifactName?: string } } | undefined;
      expect(data?.contentParams?.artifactName).toBe(artifact.name);
      expect(objectStore.deleteObjectByID).not.toHaveBeenCalled();
      expect(component.formGroup.get('artifact')?.value).toEqual(artifact);
    });

    it('deletes the artifact and clears the form control when the user confirms', async () => {
      const artifact = makeArtifact();
      dialog.open.mockReturnValue({ afterClosed: () => of(true) } as never);
      const deleteResult = new Subject<void>();
      objectStore.deleteObjectByID.mockReturnValue(deleteResult.asObservable());
      const { component } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);

      component.deleteArtifact();

      expect(objectStore.deleteObjectByID).toHaveBeenCalledWith('bucket-1', 'oid-1');

      deleteResult.next();
      deleteResult.complete();

      const control = component.formGroup.get('artifact');
      expect(control?.value).toBeNull();
      expect(control?.dirty).toBe(true);
      expect(control?.touched).toBe(true);
    });
  });

  describe('thumbnail / icon preview', () => {
    it('renders <img> with the signed thumbnail URL when mime is image and endpoint returns a uri', async () => {
      const artifact = makeArtifact({ mimeType: 'image/png', name: 'photo.png' });
      objectStore.getThumbnailUriByID.mockReturnValue(of({ uri: 'https://cdn.example/photo-thumb.jpg' }));
      const { fixture } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);
      TestBed.flushEffects();
      fixture.detectChanges();

      const host = fixture.nativeElement as HTMLElement;
      const img = host.querySelector('img.artifact-thumbnail') as HTMLImageElement | null;
      expect(img).not.toBeNull();
      expect(img?.src).toBe('https://cdn.example/photo-thumb.jpg');
      expect(host.querySelector('mat-icon.artifact-icon')).toBeNull();
      expect(objectStore.getThumbnailUriByID).toHaveBeenCalledWith('bucket-1', 'oid-1');
    });

    it('renders <mat-icon> with the mime-mapped icon for non-image artifacts', async () => {
      const artifact = makeArtifact({ mimeType: 'application/pdf', name: 'manual.pdf' });
      const { fixture } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);
      TestBed.flushEffects();
      fixture.detectChanges();

      const host = fixture.nativeElement as HTMLElement;
      expect(host.querySelector('img.artifact-thumbnail')).toBeNull();
      const icon = host.querySelector('mat-icon.artifact-icon');
      expect(icon).not.toBeNull();
      expect(icon?.textContent?.trim()).toBe('picture_as_pdf');
      expect(objectStore.getThumbnailUriByID).not.toHaveBeenCalled();
    });

    it('renders <mat-icon> when the thumbnail endpoint returns null (404)', async () => {
      const artifact = makeArtifact({ mimeType: 'image/png', name: 'photo.png' });
      objectStore.getThumbnailUriByID.mockReturnValue(of(null));
      const { fixture } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);
      TestBed.flushEffects();
      fixture.detectChanges();

      const host = fixture.nativeElement as HTMLElement;
      expect(host.querySelector('img.artifact-thumbnail')).toBeNull();
      const icon = host.querySelector('mat-icon.artifact-icon');
      expect(icon).not.toBeNull();
      expect(icon?.textContent?.trim()).toBe('image');
    });

    it('renders <mat-icon> when showThumbnail is false, even for image mime', async () => {
      const config = makeConfig();
      config.showThumbnail = false;
      const artifact = makeArtifact({ mimeType: 'image/png', name: 'photo.png' });
      const { fixture } = await setupArtifactComponent(config, artifact, dialog, objectStore);
      TestBed.flushEffects();
      fixture.detectChanges();

      const host = fixture.nativeElement as HTMLElement;
      expect(host.querySelector('img.artifact-thumbnail')).toBeNull();
      expect(host.querySelector('mat-icon.artifact-icon')).not.toBeNull();
      expect(objectStore.getThumbnailUriByID).not.toHaveBeenCalled();
    });

    it('mimeIcon() falls back to insert_drive_file for unknown mime types', async () => {
      const { component } = await setupArtifactComponent(makeConfig(), makeArtifact(), dialog, objectStore);

      expect(component.mimeIcon('application/x-unknown-format')).toBe('insert_drive_file');
      expect(component.mimeIcon(undefined)).toBe('insert_drive_file');
    });
  });

  describe('multi-valued', () => {
    function makeMultiConfig(multiplicity: BaseEntityAttrDescriptor['multiplicity'] = '0..n', maxOccurs?: number): BaseEntityAttrDescriptor {
      const config = makeConfig();
      config.multiplicity = multiplicity;
      config.maxOccurs = maxOccurs;
      return config;
    }

    const first = makeArtifact({ objectId: 'oid-1', name: 'one.pdf' });
    const second = makeArtifact({ objectId: 'oid-2', name: 'two.png', mimeType: 'image/png' });

    async function setupMulti(config: BaseEntityAttrDescriptor, value: unknown) {
      return setupArtifactComponent(config, value as ArtifactAttr | null, dialog, objectStore);
    }

    it('reads null as no artifacts', async () => {
      expect((await setupMulti(makeMultiConfig(), null)).component.artifacts()).toEqual([]);
    });

    it('reads a legacy single object as one artifact', async () => {
      expect((await setupMulti(makeMultiConfig(), first)).component.artifacts()).toEqual([first]);
    });

    it('shows editable images in the album with per-image removal and keeps other files and upload available', async () => {
      objectStore.getThumbnailUriByID.mockReturnValue(of({ uri: 'https://cdn.example/two-thumb.jpg' }));
      const { fixture } = await setupMulti(makeMultiConfig(), [first, second]);
      const host = fixture.nativeElement as HTMLElement;
      const album = host.querySelectorAll('[data-testid="artifact-album"] .artifact-album__tile');

      expect(album).toHaveLength(1);
      expect(album[0].querySelector('img')?.getAttribute('src')).toBe('https://cdn.example/two-thumb.jpg');
      expect(album[0].querySelector('button[aria-label="Delete artifact reference"]')).not.toBeNull();
      expect(Array.from(host.querySelectorAll('li a')).map((link) => link.textContent?.trim())).toEqual(['one.pdf']);
      expect(host.querySelectorAll('button[aria-label="Delete artifact reference"]')).toHaveLength(2);
      expect(host.querySelector('app-artifact-selector')).not.toBeNull();

      dialog.open.mockReturnValue({ afterClosed: () => of(false) } as never);
      (album[0].querySelector('.artifact-album__remove') as HTMLButtonElement).click();

      expect(dialog.open).toHaveBeenCalled();
      expect(objectStore.deleteObjectByID).not.toHaveBeenCalled();
    });

    it('opens the image viewer on the selected photo from the album', async () => {
      const firstImage = makeArtifact({ objectId: 'image-1', name: 'one.jpg', mimeType: 'image/jpeg' });
      const secondImage = makeArtifact({ objectId: 'image-2', name: 'two.jpg', mimeType: 'image/jpeg' });
      const { fixture } = await setupMulti(makeMultiConfig(), [first, firstImage, secondImage]);
      const albumButtons = (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('.artifact-album__item');

      albumButtons[1].click();

      expect(dialog.open).toHaveBeenCalledWith(
        ArtifactImageViewerDialog,
        expect.objectContaining({ data: { artifacts: [firstImage, secondImage], initialIndex: 1 } }),
      );
      expect(objectStore.getObjectUriByID).not.toHaveBeenCalled();
    });

    it('shows the images of a read-only control as an album and keeps the other files in the list', async () => {
      objectStore.getThumbnailUriByID.mockReturnValue(of({ uri: 'https://cdn.example/two-thumb.jpg' }));
      const config = makeMultiConfig();
      config.disabled = true;
      const { fixture } = await setupMulti(config, [first, second]);
      const host = fixture.nativeElement as HTMLElement;

      const album = host.querySelectorAll('[data-testid="artifact-album"] .artifact-album__item');
      expect(album).toHaveLength(1);
      expect(album[0].querySelector('img')?.getAttribute('src')).toBe('https://cdn.example/two-thumb.jpg');
      expect(Array.from(host.querySelectorAll('li a')).map((link) => link.textContent?.trim())).toEqual(['one.pdf']);
    });

    it('does not show an album when an editable multi-valued control has no images', async () => {
      const { fixture } = await setupMulti(makeMultiConfig(), [first]);
      const host = fixture.nativeElement as HTMLElement;

      expect(host.querySelector('[data-testid="artifact-album"]')).toBeNull();
      expect(host.querySelectorAll('li a')).toHaveLength(1);
    });

    it('fetches a thumbnail per image artifact, keyed by objectId', async () => {
      objectStore.getThumbnailUriByID.mockReturnValue(of({ uri: 'https://cdn.example/two-thumb.jpg' }));
      const { component } = await setupMulti(makeMultiConfig(), [first, second]);

      expect(objectStore.getThumbnailUriByID).toHaveBeenCalledTimes(1);
      expect(objectStore.getThumbnailUriByID).toHaveBeenCalledWith('bucket-1', 'oid-2');
      expect(component.thumbnailUrlOf(second)).toBe('https://cdn.example/two-thumb.jpg');
      expect(component.thumbnailUrlOf(first)).toBeNull();
    });

    it('appends an upload instead of replacing', async () => {
      const { component } = await setupMulti(makeMultiConfig(), [first]);

      component.onArtifactUploaded(second);

      const control = component.formGroup.get('artifact');
      expect(control?.value).toEqual([first, second]);
      expect(control?.dirty).toBe(true);
    });

    it('deletes only the chosen artifact after confirmation', async () => {
      dialog.open.mockReturnValue({ afterClosed: () => of(true) } as never);
      objectStore.deleteObjectByID.mockReturnValue(of(undefined));
      const { component } = await setupMulti(makeMultiConfig(), [first, second]);

      component.deleteArtifact(second);

      expect(objectStore.deleteObjectByID).toHaveBeenCalledWith('bucket-1', 'oid-2');
      expect(component.formGroup.get('artifact')?.value).toEqual([first]);
    });

    it('hides the selector once the count reaches the upper bound', async () => {
      const { component, fixture } = await setupMulti(makeMultiConfig('0..x', 2), [first]);
      const host = fixture.nativeElement as HTMLElement;
      expect(host.querySelector('app-artifact-selector')).not.toBeNull();

      component.onArtifactUploaded(second);
      fixture.detectChanges();

      expect(component.canAdd()).toBe(false);
      expect(host.querySelector('app-artifact-selector')).toBeNull();
    });

    it('treats 1..x with maxOccurs 1 as single-valued', async () => {
      const { component } = await setupMulti(makeMultiConfig('1..x', 1), first);

      component.onArtifactUploaded(second);

      expect(component.multiValued()).toBe(false);
      expect(component.canAdd()).toBe(true);
      expect(component.formGroup.get('artifact')?.value).toEqual(second);
    });
  });

  describe('template', () => {
    it('renders the artifact name and a delete button when an artifact is present and the control is enabled', async () => {
      const artifact = makeArtifact({ name: 'manual.pdf' });
      const { fixture } = await setupArtifactComponent(makeConfig(), artifact, dialog, objectStore);
      const host = fixture.nativeElement as HTMLElement;

      expect(host.querySelector('a')?.textContent?.trim()).toBe('manual.pdf');
      expect(host.querySelector('button[aria-label="Delete artifact reference"]')).not.toBeNull();
      expect(host.querySelector('app-artifact-selector')).not.toBeNull();
    });

    it('hides the delete button and the upload selector when the descriptor is disabled', async () => {
      const config = makeConfig();
      config.disabled = true;
      const { fixture } = await setupArtifactComponent(config, makeArtifact(), dialog, objectStore);
      const host = fixture.nativeElement as HTMLElement;

      expect(host.querySelector('button[aria-label="Delete artifact reference"]')).toBeNull();
      expect(host.querySelector('app-artifact-selector')).toBeNull();
    });

    it('renders the value as a heading when isHeading is set', async () => {
      const config = makeConfig();
      config.isHeading = true;
      const entity = new TestEntity('1', 'name');
      Reflect.set(entity, 'artifact', 'Section Title');

      const harness = await setupFormControlTest(ArtifactComponent, config, entity, [
        { provide: MatDialog, useValue: dialog },
        { provide: ObjectStoreService, useValue: objectStore },
      ]);

      expect((harness.fixture.nativeElement as HTMLElement).querySelector('h3')?.textContent).toBe('Section Title');
    });

    it('renders nothing when the descriptor is not visible', async () => {
      const config = makeConfig();
      config.visible = false;
      const { fixture } = await setupArtifactComponent(config, makeArtifact(), dialog, objectStore);
      const host = fixture.nativeElement as HTMLElement;

      expect(host.querySelector('fieldset')).toBeNull();
      expect(host.querySelector('h3')).toBeNull();
    });
  });
});
