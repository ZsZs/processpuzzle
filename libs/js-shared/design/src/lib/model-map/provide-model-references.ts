import { Provider } from '@angular/core';
import { provideEntityModelReferences } from '@processpuzzle/base-entity';
import { provideEventModelReferences } from '@processpuzzle/base-event';
import { provideRuleModelReferences } from '@processpuzzle/base-rule';
import { provideStateModelReferences } from '@processpuzzle/base-state';
import { provideWorkflowModelReferences } from '@processpuzzle/base-workflow';

/**
 * Registers the contributors of every feature the model map covers so far. A hosting application spreads this into
 * its providers once; the features themselves stay unaware of the map.
 *
 * Document and widget contributors join this list as their features land.
 */
export function provideModelReferences(): Provider[] {
  return [...provideEntityModelReferences(), ...provideRuleModelReferences(), ...provideStateModelReferences(), ...provideEventModelReferences(), ...provideWorkflowModelReferences()];
}
