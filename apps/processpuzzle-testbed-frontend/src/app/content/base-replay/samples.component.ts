import { Component } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';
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
  imports: [TranslocoDirective, WidgetHostComponent],
  template: `
    <ng-container *transloco="let t; prefix: 'base-replay'">
      <section class="samples">
        <p>{{ t('samples_desc_1') }}</p>
        <p>{{ t('samples_desc_2') }}</p>
        <pp-widget-host data-testid="replay-sample" [widget]="widget" />
      </section>
    </ng-container>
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
