import { Provider } from '@angular/core';
import { provideDocumentModelReferences } from '@processpuzzle/base-document';
import { provideEntityModelReferences } from '@processpuzzle/base-entity';
import { provideEventModelReferences } from '@processpuzzle/base-event';
import { provideRuleModelReferences } from '@processpuzzle/base-rule';
import { provideStateModelReferences } from '@processpuzzle/base-state';
import { provideWorkflowModelReferences } from '@processpuzzle/base-workflow';
import { provideWidgetModelReferences } from '@processpuzzle/widgets';

/**
 * Registers the contributors of every feature the model map covers. A hosting application spreads this into
 * its providers once; the features themselves stay unaware of the map.
 */
export function provideModelReferences(): Provider[] {
  return [...provideEntityModelReferences(), ...provideRuleModelReferences(), ...provideStateModelReferences(), ...provideEventModelReferences(), ...provideWorkflowModelReferences(), ...provideDocumentModelReferences(), ...provideWidgetModelReferences()];
}
