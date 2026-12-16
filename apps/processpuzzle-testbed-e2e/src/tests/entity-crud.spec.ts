import { defineEntityCrudSuite } from '@processpuzzle/e2e-testing';
import { testConfig } from '../../playwright.config';
import { removeWorkflowInstancesOfFixture } from '../support/fixture-cleanup';
import { REGISTRY_PATH } from '../support/global-setup';

defineEntityCrudSuite({
  registryPath: REGISTRY_PATH,
  routePrefix: testConfig.routePrefix,
  // An order starts a workflow run, and deleting the order does not end it; without this every run of the suite left its runs in the task dashboard.
  afterFixtureRemoved: removeWorkflowInstancesOfFixture,
  excludedEntities: [
    {
      entityName: 'State Machine Definition',
      // Four cross-field invariants stand between the generated fixture and a saved machine, and no generic
      // value satisfies any of them. The POST comes back 400 request.validation-failed on the first:
      //   - `states` is `minItems: 1` in base-state-api.yaml, and this suite never fills an embedded list —
      //     that is the relationship suite's job, and it needs a saved owner to start from.
      //   - `entityName` has to name an entity type base-entity manages, `stateAttributeKey` a TEXT or ENUM
      //     attribute *of that type*, and `initialStateKey` one of the state keys declared above — all three
      //     checked by StateMachineTopologyValidator, all three filled here with generated prose.
      // Authoring a machine is covered by base-state-frontend's own unit tests and by the seeded machines in
      // processpuzzle-testbed-state-machines.yaml. Drop this entry if the fixture factory ever learns to seed
      // an entity from application-supplied values.
      reason: 'a state machine needs at least one state and an entityName/stateAttributeKey pair naming a real base-entity type, none of which generated fixture data can produce',
    },
    {
      entityName: 'Workflow',
      // `tasks` is `required` in WorkflowInput, and this suite never fills an embedded list — that
      // is the relationship suite's job, and it needs a saved owner to start from. The POST comes back
      // 400 request.validation-failed before anything else in the workflow can be exercised. Authoring a
      // workflow is covered by base-workflow-frontend's own unit tests and by the seeded workflow in
      // processpuzzle-testbed-workflows.yaml.
      reason: 'a workflow requires at least one task, and this suite cannot fill an embedded list',
    },
    {
      entityName: 'Task Definition',
      // The same shape of exclusion as the workflow above, one control type over: `performedByRoles` is
      // `minItems: 1` in TaskDefinitionInput, and it is a RELATED_ENTITIES control — which this suite
      // deliberately never fills, a relationship not being a scalar. So Save stays disabled on a pristine
      // invalid form and the POST is never sent. Authoring a task is covered by base-workflow-frontend's own
      // unit tests, by the seeded tasks in processpuzzle-testbed-workflows.yaml, and end-to-end by the
      // [Workflow Role Definition] relationship cases, which exercise the same control against a creatable
      // owner. Drop this entry if the fixture factory ever learns to attach a reference.
      reason: 'a task requires at least one performing role, and this suite cannot fill a relationship control',
    },
    {
      entityName: 'Recognition Profile',
      // The same shape of exclusion as the state machine above. `entityName` has to name an entity type
      // base-entity manages and is 1:1 with it — a second profile for one type is a 409 — and
      // `identifierAttributeKey`, when filled, a TEXT attribute of that type. Generated prose satisfies
      // neither, so the POST comes back 404 ai.profile.entity-not-found. Authoring a profile is covered by
      // base-ai-frontend's and base-ai-backend's own tests and by the seeded `boat` profile.
      reason: 'a recognition profile must name a real base-entity type, one profile per type, which generated fixture data cannot produce',
    },
    {
      entityName: 'Workflow Instance',
      // Not a fixture problem: the runtime side of base-workflow-api.yaml has no PUT at all. An instance is
      // started by POST /instances with a StartWorkflowRequest — a different schema from the instance it
      // returns — cancelled by DELETE, and never edited. The descriptor says so with `isAbstract`, which
      // disables New, Edit, Delete and Save, so there is nothing here for a CRUD suite to drive.
      reason: 'workflow instances are read-only by contract; the descriptor is isAbstract, so New/Edit/Delete/Save are all disabled',
    },
    {
      entityName: 'Calculation Definition',
      // A definition *is* its YAML `source`: the id, name, version and output entity are read back out of it,
      // so the form shows them disabled and has no identification attribute to build a fixture around — the
      // generator stops with "no identification attr" before anything is sent. And generated prose is not a
      // valid calculation, which the backend rejects with its static validation. Authoring is covered by
      // base-calculation-frontend's own tests and the seeded definitions in the calculation seed files. Drop this
      // entry if the fixture factory ever learns to take a whole payload from the application.
      reason: 'a definition is created from YAML whose keys name it, which generated fixture data cannot produce',
    },
    {
      entityName: 'Organization Unit',
      // A unit is never deleted — a stored value may carry it, so the contract has no DELETE and the descriptor offers none —
      // and this suite creates a fixture and removes it again. Its kind has to be one of the catalog's and its factor a
      // positive decimal, which generated prose is not either. Authoring a unit is covered by base-entity-frontend's own
      // tests and OrganizationUnitsIntegrationTest. Drop this entry if the fixture factory ever learns to leave a row behind.
      reason: 'a unit is retired, never deleted, and its kind and factor are not generic values',
    },
    {
      entityName: 'Exchange Rate',
      // A rate is between two *different* currencies, and the generator takes the first option for both dropdowns, so the POST
      // comes back 422 on the first. The rate and the date have to fit their patterns too. Authoring a rate is covered by
      // base-entity-frontend's own tests and ExchangeRatesIntegrationTest. Drop this entry if the fixture factory ever learns to
      // pick different options for two dropdowns of one entity.
      reason: 'a rate is between two different currencies, and the generated fixture picks the same option twice',
    },
    {
      entityName: 'IssuedDocument',
      // Every field is the server's: a signature is recorded by POST .../signatures, which needs a published
      // report and a signer, and the descriptor is `isReadOnly` with no identification attribute to build a
      // fixture around. The generator fails with "no identification attr" before anything is sent. The
      // screen is covered by base-document-frontend's own tests and FindIssuedDocumentsTest.
      reason: 'issued documents are recorded by signing a report, never created or edited through a form',
    },
  ],
  fixtureOverrides: [
    {
      // The generator ticks every checkbox, so a generated definition is embedded AND a context object, which the backend
      // rejects: a context object is always a stand-alone entity. Pinned off, as the other rule-bound fields are.
      entityName: 'Entity Definition',
      // Layout is pinned empty too: the generator fills it with prose that names no attribute, which the backend rejects.
      create: { canContextObject: 'false', layoutText: '' },
      update: { canContextObject: 'false', layoutText: '' },
      reason: 'canContextObject is only allowed on a stand-alone definition, and the generator ticks Embedded too; the layout must name existing attributes',
    },
    {
      // The generator takes the first Kind, SYSTEM, which is the one kind that keeps the subject fields — but
      // also the first Action, CREATED, while filling State. EventDefinition.validate allows a state only with
      // STATE_CHANGED, so the POST came back 400 and the read-back found State empty. Pinned on both steps,
      // since the update would otherwise move on to the next option. A SYSTEM definition also needs its optional
      // subjectType, which the generic fixture factory deliberately leaves unset.
      entityName: 'Event Definition',
      create: { kind: 'SYSTEM', subjectType: 'order', action: 'STATE_CHANGED' },
      update: { kind: 'SYSTEM', subjectType: 'order', action: 'STATE_CHANGED' },
      reason: "a SYSTEM definition needs a subjectType, and 'state' is only meaningful with action STATE_CHANGED",
    },
    {
      // ToolDefinitionMapper always emits an auth block, so its optional type must be supplied even though the
      // generic fixture factory leaves optional dropdowns untouched.
      entityName: 'Tool Definition',
      create: { type: 'NONE' },
      update: { type: 'NONE' },
      reason: 'the auth object requires a type when the mapper emits it',
    },
    {
      // The generator picks the first entity type for Subject Definition and the first Lifecycle, AUTO_CREATE, then
      // moves on to the next on the update. Writable states are kept only for STATE_BOUND — the mapper drops them
      // otherwise — so the generated chips would not survive a save under any other lifecycle. Pinned on both steps
      // to a seeded entity type and STATE_BOUND. Saving does not check the states against the entity's machine; the
      // release does (ChatDefinitionReleaseParticipant). The key's pattern comes from the descriptor.
      entityName: 'Chat Definition',
      create: { subjectDefinition: 'order', lifecycle: 'STATE_BOUND' },
      update: { subjectDefinition: 'order', lifecycle: 'STATE_BOUND' },
      reason: 'a chat definition names a real entity type, and only a STATE_BOUND one keeps the writable states the generator fills',
    },
  ],
});
