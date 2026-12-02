import { ChangeDetectionStrategy, Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MAT_DIALOG_DATA, MatDialogClose, MatDialogContent, MatDialogTitle } from '@angular/material/dialog';
import { catchError, map, of, Subject, switchMap } from 'rxjs';
import { ObjectStoreService } from '../../object-store/object-store.service';
import { ArtifactAttr } from './artifact-attr';

export interface ArtifactImageViewerDialogData {
  artifacts: ArtifactAttr[];
  initialIndex: number;
}

@Component({
  selector: 'app-artifact-image-viewer-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatDialogClose, MatDialogContent, MatDialogTitle, MatIconButton, MatIcon],
  template: `
    <div class="artifact-image-viewer__header">
      <h2 mat-dialog-title>{{ currentArtifact()?.name }}</h2>
      <button type="button" mat-icon-button mat-dialog-close aria-label="Close image viewer">
        <mat-icon>close</mat-icon>
      </button>
    </div>
    <mat-dialog-content class="artifact-image-viewer__content">
      @if (artifacts.length > 1) {
        <button type="button" mat-icon-button aria-label="Previous image" [disabled]="currentIndex() === 0" (click)="showPrevious()">
          <mat-icon>chevron_left</mat-icon>
        </button>
      }
      <div class="artifact-image-viewer__stage">
        @if (imageUrl(); as uri) {
          <img [src]="uri" [alt]="currentArtifact()?.name ?? ''" />
        } @else if (imageLoadFailed()) {
          <p role="alert">Image could not be loaded.</p>
        } @else {
          <p role="status">Loading image…</p>
        }
      </div>
      @if (artifacts.length > 1) {
        <button type="button" mat-icon-button aria-label="Next image" [disabled]="currentIndex() === artifacts.length - 1" (click)="showNext()">
          <mat-icon>chevron_right</mat-icon>
        </button>
      }
    </mat-dialog-content>
    @if (artifacts.length > 1) {
      <p class="artifact-image-viewer__counter" aria-live="polite">{{ currentIndex() + 1 }} / {{ artifacts.length }}</p>
    }
  `,
  styles: [
    `
      .artifact-image-viewer__header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 16px;
      }
      .artifact-image-viewer__header h2 {
        margin: 0;
        overflow-wrap: anywhere;
      }
      mat-dialog-content.artifact-image-viewer__content {
        display: flex;
        align-items: center;
        justify-content: center;
        gap: 8px;
        max-height: 80vh;
      }
      .artifact-image-viewer__stage {
        display: flex;
        align-items: center;
        justify-content: center;
        min-width: 0;
        min-height: min(60vh, 500px);
        flex: 1;
      }
      .artifact-image-viewer__stage img {
        display: block;
        max-width: 100%;
        max-height: 75vh;
        object-fit: contain;
      }
      .artifact-image-viewer__counter {
        margin: 0;
        text-align: center;
      }
    `,
  ],
})
export class ArtifactImageViewerDialog implements OnInit {
  private readonly data = inject<ArtifactImageViewerDialogData>(MAT_DIALOG_DATA);
  private readonly objectStoreService = inject(ObjectStoreService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly imageSelection = new Subject<ArtifactAttr>();

  readonly artifacts = this.data.artifacts;
  readonly currentIndex = signal(Math.max(0, Math.min(this.data.initialIndex, this.artifacts.length - 1)));
  readonly currentArtifact = computed<ArtifactAttr | null>(() => this.artifacts[this.currentIndex()] ?? null);
  readonly imageUrl = signal<string | null>(null);
  readonly imageLoadFailed = signal(false);

  ngOnInit(): void {
    this.imageSelection
      .pipe(
        switchMap((artifact) =>
          this.objectStoreService.getObjectUriByID(artifact.bucket, artifact.objectId).pipe(
            map(({ uri }) => uri || null),
            catchError(() => of(null)),
          ),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((uri) => {
        this.imageUrl.set(uri);
        this.imageLoadFailed.set(!uri);
      });
    this.loadImage(this.currentIndex());
  }

  showPrevious(): void {
    this.loadImage(this.currentIndex() - 1);
  }

  showNext(): void {
    this.loadImage(this.currentIndex() + 1);
  }

  private loadImage(index: number): void {
    const artifact = this.artifacts[index];
    if (!artifact) return;

    this.currentIndex.set(index);
    this.imageUrl.set(null);
    this.imageLoadFailed.set(false);
    this.imageSelection.next(artifact);
  }
}