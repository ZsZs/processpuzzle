import { Component } from '@angular/core';
import { TRACK_REPLAY_WIDGET } from '@processpuzzle/base-replay';
import { HostedWidget, WidgetHostComponent } from '@processpuzzle/widgets';
import { syntheticReplayProps } from './replay-sample';

/**
 * The `track-replay` widget on a generic synthetic fleet, placed the way a page places it: through the widget host, so
 * the widget's component is fetched on first use.
 */
@Component({
  selector: 'base-replay-samples',
  standalone: true,
  imports: [WidgetHostComponent],
  template: `
    <section class="samples">
      <pp-widget-host data-testid="replay-sample" [widget]="widget" />
    </section>
  `,
  styles: `
    .samples {
      padding: 16px;
      max-width: 1100px;
    }
  `,
})
export class SamplesComponent {
  protected readonly widget: HostedWidget = { id: 'replay-sample', type: TRACK_REPLAY_WIDGET, props: syntheticReplayProps() };
}
