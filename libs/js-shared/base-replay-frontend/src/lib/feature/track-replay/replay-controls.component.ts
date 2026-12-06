import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { TranslocoPipe } from '@jsverse/transloco';
import { formatClock } from '../../domain/format-clock';
import { ReplayClock } from '../../domain/replay-clock';

/**
 * Play / pause, the scrubber, the time shown against the scene's zero, the speed, fit and follow. It drives the clock
 * directly; the widget only hears about fit and follow, which are about the view, not the time.
 */
@Component({
  selector: 'pp-replay-controls',
  standalone: true,
  imports: [MatIcon, MatIconButton, TranslocoPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="pp-replay-controls">
      <button mat-icon-button type="button" data-testid="replay-play" [attr.aria-label]="(clock().playing() ? 'base_replay.controls.pause' : 'base_replay.controls.play') | transloco" (click)="clock().toggle()">
        <mat-icon>{{ clock().playing() ? 'pause' : 'play_arrow' }}</mat-icon>
      </button>
      <input
        class="pp-replay-controls__scrubber"
        type="range"
        data-testid="replay-scrubber"
        step="1"
        [min]="clock().range().start"
        [max]="clock().range().end"
        [value]="clock().time()"
        [attr.aria-label]="'base_replay.controls.scrubber' | transloco"
        (input)="seek($event)"
      />
      <span class="pp-replay-controls__time" data-testid="replay-time" [attr.aria-label]="'base_replay.controls.time' | transloco">{{ label() }}</span>
      <select class="pp-replay-controls__speed" data-testid="replay-speed" [attr.aria-label]="'base_replay.controls.speed' | transloco" (change)="setSpeed($event)">
        @for (speed of speeds(); track speed) {
          <option [value]="speed" [selected]="speed === clock().speed()">{{ speed }}×</option>
        }
      </select>
      <button mat-icon-button type="button" data-testid="replay-fit" [attr.aria-label]="'base_replay.controls.fit' | transloco" (click)="fit.emit()">
        <mat-icon>fit_screen</mat-icon>
      </button>
      <button
        mat-icon-button
        type="button"
        data-testid="replay-follow"
        [disabled]="!canFollow()"
        [attr.aria-pressed]="following()"
        [attr.aria-label]="(following() ? 'base_replay.controls.unfollow' : 'base_replay.controls.follow') | transloco"
        (click)="followToggle.emit()"
      >
        <mat-icon>{{ following() ? 'location_disabled' : 'my_location' }}</mat-icon>
      </button>
    </div>
  `,
  styles: `
    .pp-replay-controls {
      display: flex;
      align-items: center;
      gap: 0.5rem;
    }
    .pp-replay-controls__scrubber {
      flex: 1;
      min-width: 6rem;
    }
    .pp-replay-controls__time {
      min-width: 4.5rem;
      font-variant-numeric: tabular-nums;
      text-align: end;
    }
  `,
})
export class ReplayControlsComponent {
  readonly clock = input.required<ReplayClock>();
  /** The moment shown as 00:00. */
  readonly timeZero = input<number>(0);
  readonly speeds = input<number[]>([1, 5, 15, 30, 60]);
  readonly canFollow = input<boolean>(false);
  readonly following = input<boolean>(false);

  readonly fit = output<void>();
  readonly followToggle = output<void>();

  protected readonly label = computed(() => `${formatClock(this.clock().time() - this.timeZero())} / ${formatClock(this.clock().range().end - this.timeZero())}`);

  protected seek(event: Event): void {
    this.clock().seek(Number((event.target as HTMLInputElement).value));
  }

  protected setSpeed(event: Event): void {
    this.clock().setSpeed(Number((event.target as HTMLSelectElement).value));
  }
}
