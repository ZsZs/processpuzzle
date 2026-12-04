import { HttpClient } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { ObjectStoreService } from '@processpuzzle/base-entity';
import { RUNTIME_CONFIGURATION, serviceRootOf } from '@processpuzzle/util';
import { pickVideoRow, storedObjectOf, VideoPlayerRow } from './video-player.model';

/**
 * Plays either an entity-backed video or a direct public source in the application's language, beside its associated text.
 * Entity-backed placements choose their rows with an entity name, an RSQL query, and the attribute that holds the video.
 */
@Component({
  selector: 'pp-video-player',
  standalone: true,
  imports: [TranslocoPipe],
  template: `
    <div class="pp-video-player">
      @if (playerLoading()) {
        <p>{{ 'widgets.video_player.loading' | transloco }}</p>
      } @else if (hasPlayerSource()) {
        @if (playerVideoUri(); as uri) {
          <video class="pp-video-player__video" controls [src]="uri" preload="metadata"></video>
        } @else {
          <p>{{ 'widgets.video_player.no_video' | transloco }}</p>
        }
        @if (playerText(); as text) {
          <div class="pp-video-player__text">{{ text }}</div>
        }
      } @else {
        <p>{{ 'widgets.video_player.not_found' | transloco }}</p>
      }
    </div>
  `,
  styles: [
    `
      .pp-video-player {
        max-width: 960px;
        padding: 16px;
      }
      .pp-video-player__video {
        width: 100%;
        background: #000;
      }
      .pp-video-player__text {
        margin-top: 16px;
        white-space: pre-wrap;
        line-height: 1.5;
      }
    `,
  ],
})
export class VideoPlayerComponent {
  private readonly http = inject(HttpClient);
  private readonly objectStore = inject(ObjectStoreService);
  private readonly transloco = inject(TranslocoService);
  private readonly root = serviceRootOf(inject(RUNTIME_CONFIGURATION), 'BACKEND_SERVICE_ROOT');

  /** The entity whose rows are read, by its definition code. */
  readonly entityName = input<string | null>(null);
  /** An RSQL query over that entity, such as `name==entity-designer`. */
  readonly query = input<string | null>(null);
  /** The ARTIFACT attribute that holds the video. */
  readonly attribute = input<string | null>(null);
  /** A text attribute shown beneath the video, when there is one. */
  readonly textAttribute = input<string>('');
  /** A direct source lets shared catalog consumers reuse the same player without tenant entity lookups. */
  readonly directSource = input(false);
  /** Resolved same-origin media URL when `directSource` is true. */
  readonly sourceUri = input<string | null>(null);
  /** Associated text when `directSource` is true. */
  readonly sourceText = input('');
  /** Loading state for the direct source. */
  readonly sourceLoading = input(false);

  private readonly entityLoading = signal(true);
  private readonly rows = signal<VideoPlayerRow[]>([]);
  private readonly language = toSignal(this.transloco.langChanges$, { initialValue: this.transloco.getActiveLang() });
  readonly row = computed(() => pickVideoRow(this.rows(), this.language()));
  readonly videoUri = signal<string | null>(null);
  protected readonly playerLoading = computed(() => this.directSource() ? this.sourceLoading() : this.entityLoading());
  protected readonly playerVideoUri = computed(() => this.directSource() ? this.sourceUri() : this.videoUri());
  protected readonly playerText = computed(() => {
    if (this.directSource()) return this.sourceText();
    const row = this.row();
    return row ? this.text(row) : '';
  });
  protected readonly hasPlayerSource = computed(() => this.directSource() ? !!this.sourceUri() : !!this.row());

  constructor() {
    effect((onCleanup) => {
      if (this.directSource()) {
        this.rows.set([]);
        this.videoUri.set(null);
        this.entityLoading.set(false);
        return;
      }
      const entityName = this.entityName();
      const query = this.query();
      const attribute = this.attribute();
      if (!entityName || !query || !attribute) {
        this.rows.set([]);
        this.entityLoading.set(false);
        return;
      }
      this.entityLoading.set(true);
      const encodedQuery = encodeURIComponent(query);
      const subscription = this.http.get<{ content: VideoPlayerRow[] }>(`${this.root}/entities/${entityName}?size=50&rsql=${encodedQuery}`).subscribe({
        next: ({ content }) => {
          this.rows.set(content ?? []);
          this.entityLoading.set(false);
        },
        error: () => this.entityLoading.set(false),
      });
      onCleanup(() => subscription.unsubscribe());
    });

    effect((onCleanup) => {
      const attribute = this.attribute();
      const stored = attribute ? storedObjectOf(this.row(), attribute) : undefined;
      if (!stored) {
        this.videoUri.set(null);
        return;
      }
      const subscription = this.objectStore.getObjectUriByID(stored.bucket, stored.objectId).subscribe(({ uri }) => this.videoUri.set(uri ?? null));
      onCleanup(() => subscription.unsubscribe());
    });
  }

  protected text(row: VideoPlayerRow): string {
    const value = row.payload[this.textAttribute()];
    return typeof value === 'string' ? value : '';
  }
}
