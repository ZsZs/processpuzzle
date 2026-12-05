import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { ReplayEvent } from '../../domain/scene.types';

/** The events of a scene as markers along the time range, colored by severity; a click selects one. */
@Component({
  selector: 'pp-replay-timeline',
  standalone: true,
  imports: [TranslocoPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="pp-replay-timeline" role="group" [attr.aria-label]="'base_replay.controls.events' | transloco">
      @for (marker of markers(); track marker.event.id) {
        <button
          type="button"
          [class]="'pp-replay-timeline__marker pp-replay-timeline__marker--' + marker.event.severity"
          data-testid="replay-event"
          [style.left.%]="marker.percent"
          [title]="marker.event.label"
          [attr.aria-label]="marker.event.label"
          (click)="eventSelected.emit(marker.event)"
        ></button>
      }
    </div>
  `,
  styles: `
    .pp-replay-timeline {
      position: relative;
      height: 1rem;
      margin: 0 3rem;
    }
    .pp-replay-timeline__marker {
      position: absolute;
      top: 0;
      width: 0.6rem;
      height: 1rem;
      padding: 0;
      border: 0;
      border-radius: 0.2rem;
      transform: translateX(-50%);
      background: #1565c0;
      cursor: pointer;
    }
    .pp-replay-timeline__marker--warning {
      background: #ef6c00;
    }
    .pp-replay-timeline__marker--error {
      background: #c62828;
    }
  `,
})
export class ReplayTimelineComponent {
  readonly events = input<readonly ReplayEvent[]>([]);
  readonly start = input<number>(0);
  readonly end = input<number>(0);

  readonly eventSelected = output<ReplayEvent>();

  protected readonly markers = computed(() => {
    const span = this.end() - this.start();
    return this.events().map((event) => ({ event, percent: span > 0 ? Math.min(100, Math.max(0, ((event.t - this.start()) / span) * 100)) : 0 }));
  });
}
