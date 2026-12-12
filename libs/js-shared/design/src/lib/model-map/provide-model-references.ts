import { Provider } from '@angular/core';
import { provideEntityModelReferences } from '@processpuzzle/base-entity';
import { provideEventModelReferences } from '@processpuzzle/base-event';
import { provideRuleModelReferences } from '@processpuzzle/base-rule';
import { provideStateModelReferences } from '@processpuzzle/base-state';

/**
 * Registers the contributors of every feature the model map covers. A hosting application spreads this into
 * its providers once; the features themselves stay unaware of the map.
 *
 * Workflow, document and widget contributors join this list as their phases land.
 */
export function provideModelReferences(): Provider[] {
  return [...provideEntityModelReferences(), ...provideRuleModelReferences(), ...provideStateModelReferences(), ...provideEventModelReferences()];
}
