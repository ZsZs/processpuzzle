import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';
import { EMPTY_PUBLIC_ARTIFACT_CATALOG, findPublicArtifact, PublicArtifactCatalogService, resolvePublicArtifactUrl } from '@processpuzzle/public-artifacts';
import { VideoPlayerComponent } from '@processpuzzle/widgets';

/**
 * Loads the public video artifact named by a designer tutorial route and renders it with the shared video player.
 */
@Component({
  selector: 'pp-tutorial-viewer',
  standalone: true,
  imports: [VideoPlayerComponent],
  template: `<pp-video-player [directSource]="true" [sourceUri]="sourceUri()" [sourceText]="sourceText()" [sourceLoading]="loading()" />`,
})
export class TutorialViewerComponent {
  private readonly tutorialKey = inject(ActivatedRoute).snapshot.paramMap.get('key') ?? '';
  private readonly catalogService = inject(PublicArtifactCatalogService);
  private readonly transloco = inject(TranslocoService);
  private readonly catalog = signal(EMPTY_PUBLIC_ARTIFACT_CATALOG);
  private readonly language = toSignal(this.transloco.langChanges$, { initialValue: this.transloco.getActiveLang() });
  readonly loading = signal(true);
  private readonly artifact = computed(() => findPublicArtifact(this.catalog(), 'video', this.tutorialKey, this.language()));
  readonly sourceUri = computed(() => {
    const artifact = this.artifact();
    return artifact ? resolvePublicArtifactUrl(artifact.path) : null;
  });
  readonly sourceText = computed(() => {
    const transcript = this.artifact()?.metadata?.['transcript'];
    return typeof transcript === 'string' ? transcript : '';
  });

  constructor() {
    this.catalogService.loadCatalog().subscribe({
      next: (catalog) => {
        this.catalog.set(catalog);
        this.loading.set(false);
      },
      error: () => this.loading.set(false),
    });
  }
}
