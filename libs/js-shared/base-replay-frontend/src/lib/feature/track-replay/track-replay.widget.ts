import { Provider } from '@angular/core';
import { provideWidget, WidgetRegistration } from '@processpuzzle/widgets';
import { TRACK_REPLAY_DEFINITION } from './track-replay.definition';

export const TRACK_REPLAY_WIDGET = 'track-replay';

/**
 * Registered here, not in base-widget-frontend: the widget reads base-entity objects, and the widget library must not
 * depend on a feature library. The seed catalogue carries a copy of the definition all the same, so a designer can place
 * it; `track-replay-widget.contract.spec.ts` keeps the two equal.
 *
 * Lazy: the canvas renderer and the controls are fetched when a page first places a replay, not with the application.
 */
export const TRACK_REPLAY_WIDGET_REGISTRATION: WidgetRegistration = {
  type: TRACK_REPLAY_WIDGET,
  loadComponent: () => import('./track-replay.component').then((module) => module.TrackReplayComponent),
  definition: TRACK_REPLAY_DEFINITION,
};

export function provideTrackReplayWidget(): Provider[] {
  return provideWidget(TRACK_REPLAY_WIDGET_REGISTRATION);
}
