import type { Provider } from '@angular/core';
import { provideTrackReplayWidget } from './feature/track-replay/track-replay.widget';

/**
 * Registers the replay widgets, so an application's pages and documents can place them. Add it to the providers of the
 * application; the widget's component is fetched only when a page first places it.
 */
export function provideReplayWidgets(): Provider[] {
  return [...provideTrackReplayWidget()];
}
