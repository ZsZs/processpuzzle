/*
 * Public API Surface of @processpuzzle/base-state
 */

export { BeanRef, State, StateMachineDefinition, Transition, type PropertyMap } from './lib/domain/definition/state-machine-definition';
export { DiagramDefinition, DiagramViewport, EdgeLayout, NodeLayout, NodeSize, Point } from './lib/domain/modeler/models/diagram-definition';
export {
  BASE_STATE_TRANSLATION_SOURCE,
  BASE_STATE_TRANSLOCO_SCOPE,
  ENTITY_STATE_CONTROL_I18N_SCOPE,
  ENTITY_STATE_MACHINE_I18N_KEY,
  ENTITY_STATE_MACHINE_I18N_SCOPE,
  STATE_MACHINE_DEFINITION_I18N_SCOPE,
  STATE_MODELER_I18N_KEY,
  STATE_MACHINE_STATE_I18N_SCOPE,
  STATE_MACHINE_TRANSITION_I18N_SCOPE,
  STATE_TRANSITION_ACTION_I18N_SCOPE,
  STATE_TRANSITION_GUARD_I18N_SCOPE,
} from './lib/base-state.i18n';
export {
  STATE_MACHINE_DEFINITION_ENTITY_NAME,
  STATE_MACHINE_STATE_ENTITY_NAME,
  STATE_MACHINE_TRANSITION_ENTITY_NAME,
  STATE_TRANSITION_ACTION_ENTITY_NAME,
  STATE_TRANSITION_GUARD_ENTITY_NAME,
} from './lib/domain/definition/state-entity-names';
export { createStateMachineDefinitionDescriptor } from './lib/domain/definition/state-machine-definition.descriptors';
export { STATE_MACHINE_STATE_ID_FIELD, createStateDescriptor } from './lib/domain/definition/state.descriptors';
export { STATE_MACHINE_TRANSITION_ID_FIELD, createTransitionDescriptor } from './lib/domain/definition/transition.descriptors';
export { BEAN_REF_ID_FIELD, createActionRefDescriptor, createGuardRefDescriptor } from './lib/domain/definition/bean-ref.descriptors';
export { StateMachineDefinitionMapper } from './lib/domain/definition/state-machine-definition.mapper';
export { StateMachineDefinitionService } from './lib/domain/definition/state-machine-definition.service';
export { StateMachineDefinitionStore } from './lib/domain/definition/state-machine-definition.store';
export { DiagramDefinitionMapper } from './lib/domain/modeler/data-access/diagram-definition.mapper';
export { DiagramDefinitionService } from './lib/domain/modeler/data-access/diagram-definition.service';
export { DiagramDefinitionStore, DiagramLayoutStore } from './lib/domain/modeler/data-access/diagram-definition.store';
export { STATE_NODE_TYPE, type StateMachineGraph, type StateNode, type StateNodeData, type TransitionEdge, type TransitionEdgeData } from './lib/domain/modeler/graph/state-machine-graph';
export { StateMachineGraphConverter } from './lib/domain/modeler/graph/converters/state-machine-graph.converter';
export { DagreLayoutService } from './lib/domain/modeler/graph/layout/dagre-layout.service';
export { StateMachineCanvasComponent } from './lib/feature/modeler/components/state-machine-canvas.component';
export { StateNodeComponent } from './lib/feature/modeler/components/state-node.component';
export { DiagramSelectionService } from './lib/feature/modeler/services/diagram-selection.service';
export { StateMachineDefinitionFacade } from './lib/feature/definition/state-machine-definition.facade';
export { GovernedEntityRegistry } from './lib/domain/definition/governed-entity.registry';
export { type AvailableTransition, type EntityObjectState, type TransitionResult } from './lib/domain/operation/entity-object-state';
export { EntityObjectStateService } from './lib/domain/operation/entity-object-state.service';
export { ENTITY_STATE_MACHINE_TAB, ENTITY_STATE_MACHINE_TAB_SEGMENT } from './lib/feature/definition/entity-state-machine-tab';
export { EntityStateMachineTabComponent } from './lib/feature/definition/entity-state-machine-tab.component';
export { EntityStateMachineTabContributor, provideEntityStateMachineTab } from './lib/feature/definition/entity-state-machine-tab.contributor';
export { EntityStateControlComponent } from './lib/feature/operation/entity-state-control.component';
export { BaseStateEntityStateControl, provideEntityStateControl } from './lib/feature/operation/entity-state-control.provider';
export { BaseStateEntityStateActions } from './lib/feature/operation/entity-state-actions.provider';
export { STATE_MODELER_TAB } from './lib/feature/definition/state-modeler-tab';
export { StateModelerTabComponent } from './lib/feature/definition/state-modeler-tab.component';
export {
  StateMachineStateFacade,
  StateMachineTransitionFacade,
  StateTransitionActionFacade,
  StateTransitionGuardFacade,
} from './lib/feature/definition/state-machine-embedded.facades';
export { BASE_STATE_ENTITY_FACADES, BASE_STATE_FACADE_PROVIDERS } from './lib/base-state.providers';
export { BASE_STATE_ROUTES } from './lib/base-state.routes';
export { provideStateModelReferences, StateModelReferenceContributor } from './lib/model-reference/state-model-reference.contributor';
