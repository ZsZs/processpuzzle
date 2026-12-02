import { ANIMATION_MODULE_TYPE } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { mock, type MockProxy } from 'vitest-mock-extended';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { of, throwError } from 'rxjs';
import { ObjectStoreService } from '../../object-store/object-store.service';
import type { ArtifactAttr } from './artifact-attr';
import { ArtifactImageViewerDialog, type ArtifactImageViewerDialogData } from './artifact-image-viewer.dialog';

const artifacts: ArtifactAttr[] = [
  { bucket: 'bucket-1', objectId: 'image-1', name: 'one.jpg', mimeType: 'image/jpeg' },
  { bucket: 'bucket-1', objectId: 'image-2', name: 'two.jpg', mimeType: 'image/jpeg' },
];

describe('ArtifactImageViewerDialog', () => {
  let objectStore: MockProxy<ObjectStoreService>;

  beforeEach(async () => {
    objectStore = mock<ObjectStoreService>();
    objectStore.getObjectUriByID.mockImplementation((_bucket, objectId) => of({ uri: `https://cdn.example/${objectId}.jpg` }));

    await TestBed.configureTestingModule({
      imports: [ArtifactImageViewerDialog],
      providers: [
        { provide: ANIMATION_MODULE_TYPE, useValue: 'NoopAnimations' },
        { provide: MAT_DIALOG_DATA, useValue: { artifacts, initialIndex: 1 } satisfies ArtifactImageViewerDialogData },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
        { provide: ObjectStoreService, useValue: objectStore },
      ],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('displays the selected original and navigates within the image list', () => {
    const fixture = TestBed.createComponent(ArtifactImageViewerDialog);
    fixture.detectChanges();
    const host = fixture.nativeElement as HTMLElement;

    expect(host.querySelector('img')?.getAttribute('src')).toBe('https://cdn.example/image-2.jpg');
    expect(host.querySelector('img')?.getAttribute('alt')).toBe('two.jpg');
    expect(host.querySelector('.artifact-image-viewer__counter')?.textContent?.trim()).toBe('2 / 2');

    (host.querySelector('button[aria-label="Previous image"]') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(host.querySelector('img')?.getAttribute('src')).toBe('https://cdn.example/image-1.jpg');
    expect(host.querySelector('button[aria-label="Previous image"]')?.hasAttribute('disabled')).toBe(true);
    expect(fixture.componentInstance.currentIndex()).toBe(0);

    (host.querySelector('button[aria-label="Next image"]') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(host.querySelector('img')?.getAttribute('src')).toBe('https://cdn.example/image-2.jpg');
    expect(objectStore.getObjectUriByID).toHaveBeenCalledTimes(3);
  });

  it('shows an error when the image URI cannot be resolved', () => {
    objectStore.getObjectUriByID.mockReturnValue(throwError(() => new Error('Unavailable')));
    const fixture = TestBed.createComponent(ArtifactImageViewerDialog);
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')?.textContent?.trim()).toBe('Image could not be loaded.');
  });
});