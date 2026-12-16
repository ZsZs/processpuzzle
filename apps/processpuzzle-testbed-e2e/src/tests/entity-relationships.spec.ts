import { defineEntityRelationshipSuite } from '@processpuzzle/e2e-testing';
import { testConfig } from '../../playwright.config';
import { removeWorkflowInstancesOfFixture } from '../support/fixture-cleanup';
import { REGISTRY_PATH } from '../support/global-setup';

defineEntityRelationshipSuite({
  registryPath: REGISTRY_PATH,
  routePrefix: testConfig.routePrefix,
  // An order starts a workflow run, and deleting the order does not end it; without this every run of the suite left its runs in the task dashboard.
  afterFixtureRemoved: removeWorkflowInstancesOfFixture,
  // 'Order' used to be excluded here for its `lineItems`, whose 'total-matches-line-items' ERROR rule the
  // generated fixture could not satisfy. It needs no exclusion now: the entity moved to metadata in
  // base-entity's processpuzzle-testbed-entities.yaml, so it has no facade and never reaches the registry
  // this suite is generated from. Restore the exclusion if a synthesized descriptor puts it back.
  excludedRelationships: [
    // Both entries below are the same exclusion seen from two attributes: the flow starts by creating the
    // owner through its own form, and a State Machine Definition cannot be created from generated data at
    // all — see the reason in entity-crud.spec.ts. So neither embedded list is ever reached. EMBEDDED_COMPONENTS
    // stays covered by [App Definition] regions and [Test Entity] embeddedComponents.
    {
      entityName: 'State Machine Definition',
      attrName: 'states',
      reason: 'the owning state machine cannot be created from generated fixture data (states is minItems: 1, and entityName must name a real base-entity type)',
    },
    {
      entityName: 'State Machine Definition',
      attrName: 'transitions',
      reason: 'the owning state machine cannot be created from generated fixture data (states is minItems: 1, and entityName must name a real base-entity type)',
    },
    // The same exclusion as above, seen from base-workflow: the flow starts by creating the owner through
    // its own form, and none of these three owners can be created from generated data — a Workflow requires
    // at least one task, a Task Definition at least one performing role, and a Workflow Instance is
    // read-only by contract. See entity-crud.spec.ts for all three reasons. Every list below those owners is
    // therefore unreachable, whichever control type it uses.
    //
    // The workflow's embedded lists are named individually rather than by owner, because that is the
    // shape this suite's exclusion list takes; `artifacts` and `tools` used to be RELATED_ENTITIES and
    // `workProducts` was the pre-rename name of `artifacts`. A list added to Workflow needs an entry here,
    // or its test fails trying to create the owner — `startEvents` and `events` did, as a linked-entity cycle.
    ...(['roles', 'artifacts', 'tools', 'requiredArtifacts', 'tasks', 'authorizedRoles', 'startEvents', 'events'] as const).map((attrName) => ({
      entityName: 'Workflow',
      attrName,
      reason: 'the owning workflow cannot be created from generated fixture data (tasks is required, and this suite cannot fill an embedded list)',
    })),
    ...(['performedByRoles', 'inputs', 'outputs', 'steps'] as const).map((attrName) => ({
      entityName: 'Task Definition',
      attrName,
      reason: 'the owning task cannot be created from generated fixture data (performedByRoles is minItems: 1, and this suite cannot fill a relationship control)',
    })),
    ...(['tasks', 'artifacts'] as const).map((attrName) => ({
      entityName: 'Workflow Instance',
      attrName,
      reason: 'workflow instances are read-only by contract — the descriptor is isAbstract, so no owner can be created here',
    })),
    {
      entityName: 'App Definition',
      attrName: 'routes',
      // The backend answers the PUT with 400 app.validation.orphan-route: a route has to be reachable, and
      // nothing references one until a sidenav nav item points at its path — two embedded levels away, in a
      // different region's array, which the single-row flow here cannot reach. EMBEDDED_COMPONENTS stays
      // covered by [App Definition] regions and by [Test Entity] embeddedComponents.
      reason: "the backend's 'app.validation.orphan-route' check rejects a route that no nav item references",
    },
    {
      entityName: 'App Region',
      attrName: 'navItems',
      // Reached one level below [App Definition] regions. AppDefinitionValidator.validateRegionContents
      // allows navItems only on a 'sidenav' region, and the generated region takes the first Type option,
      // 'header' — so the PUT comes back 400 app.validation.nav-items-not-allowed. Picking 'sidenav' would
      // not help either: a generated nav item has neither a routePath (there are no routes to point at) nor
      // children, which is 'app.validation.dead-nav-item'. Nested EMBEDDED_COMPONENTS stays covered by
      // [Test Entity] embeddedComponents › Embedded Component.embeddedDetails.
      reason: "'app.validation.nav-items-not-allowed': only a sidenav region carries navItems, and a generated nav item would be a dead one",
    },
    {
      entityName: 'App Region',
      attrName: 'widgets',
      // Unlike the entries above, this one is not an invariant the fixture cannot satisfy — it is a framework
      // bug the flow reproduces. `App Widget.children` is self-referential, and an embedded store is a root
      // singleton keyed by entity name, so on a widget's own form the `children` list and the widget itself
      // resolve to the same rows (EmbeddedAggregateAccessor.levelsFor stops at the deepest occurrence of the
      // name). Editing the widget therefore saves it as its own child, and the backend rejects the PUT with
      // 400 app.validation.duplicate-widget-id. Remove this entry once nested self-containment is fixed.
      reason: 'a self-referential EMBEDDED_COMPONENTS attribute makes a row its own child on save (App Widget.children)',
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
      // Routes of a module, and of an app, that name a context. The generator fills every field, and the backend rejects
      // a contextPath on a route that is not an ENTITY route (app.validation.context-path-needs-entity), while a generated
      // route is WIDGETS. The collection path is optional, so it is left empty.
      entityName: 'App Route',
      create: { contextPath: '', filterByContext: '' },
      update: { contextPath: '', filterByContext: '' },
      reason: 'contextPath and filterByContext are only meaningful on an ENTITY route, and the generated route takes the first kind, WIDGETS',
    },
    {
      // Working contexts of the app. The generator fills their optional references, and a generated parent names no
      // declared context, which the backend rejects with app.validation.unknown-context-parent. The count is pinned to a
      // whole number, which a generated text would not be.
      entityName: 'App Context',
      create: { parent: '', basePath: '', pickerRecent: '3' },
      update: { parent: '', basePath: '', pickerRecent: '3' },
      reason: 'a parent must name a declared context, and the picker count is a whole number; both are optional',
    },
    {
      // Reached through [Entity Definition] attributes. The generator would pick the first Value Kind, TEXT
      // (NUMBER on update), and the authoring mapper drops Date Style / Time Style for any kind but DATE /
      // DATE_TIME, so the read-back would find them empty. Both styles are pinned too: the first option of
      // each is 'none', and the backend rejects a dateFormat whose two halves are both none.
      // Multiplicity likewise: the first option, '0..1', would make the mapper drop the generated Max occurs,
      // which is sent only for the 'x' forms — so both steps pin one.
      // Shows a map, Map provider and Default country are kept only on an ADDRESS control, which needs a
      // REFERENCE value kind and so cannot share a fixture with the date styles above. The mapper drops them on
      // this one, so they are pinned to what the read-back then finds: unticked and empty. An empty Map
      // provider still opens the select and takes its first option, which the mapper drops the same way.
      // The measure options — Quantity kind, Allowed and Default unit, Decimal places, Allowed and Default currency,
      // Dimensions — are kept only on a QUANTITY, MONEY or DIMENSIONS control, which likewise needs a REFERENCE value kind.
      // This fixture's control type is a plain one, so the mapper drops them and the read-back finds them empty: pinned
      // empty, the chip inputs take no chip and the number box no digit.
      entityName: 'Entity Attribute',
      create: { valueKind: 'DATE_TIME', dateStyle: 'short', timeStyle: 'medium', multiplicity: '0..x', showMap: 'false', mapProvider: '', defaultCountry: '', quantityKind: '', allowedUnits: '', defaultUnit: '', scale: '', allowedCurrencies: '', defaultCurrency: '', dimensionCount: '' },
      update: { valueKind: 'DATE_TIME', dateStyle: 'long', timeStyle: 'short', multiplicity: '1..x', showMap: 'false', mapProvider: '', defaultCountry: '', quantityKind: '', allowedUnits: '', defaultUnit: '', scale: '', allowedCurrencies: '', defaultCurrency: '', dimensionCount: '' },
      reason: 'dateStyle / timeStyle are kept only on a DATE / DATE_TIME attribute, maxOccurs only on a 0..x / 1..x one, the map options only on an ADDRESS one, the measure options only on a QUANTITY / MONEY / DIMENSIONS one',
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
      // The owner of [Event Definition] parameters, pinned as in entity-crud.spec.ts: the generator takes the
      // first Action, CREATED, while filling State, which EventDefinition.validate allows only with
      // STATE_CHANGED — the read-back found State empty. Subject Type is a dropdown of the organization's
      // entity codes, and the backend checks every SYSTEM parameter against the subject's attributes: the
      // first code, 'boat', has no 'orderNumber', so the save came back 400 event-definition.invalid. Pinned
      // to 'order', whose attribute the parameter below names.
      entityName: 'Event Definition',
      create: { kind: 'SYSTEM', subjectType: 'order', action: 'STATE_CHANGED' },
      update: { kind: 'SYSTEM', subjectType: 'order', action: 'STATE_CHANGED' },
      reason: "'state' is only meaningful with action STATE_CHANGED, and a SYSTEM parameter must name an attribute of the subject",
    },
    {
      // A parameter's name is an identifier — `<event>.<name>` in a context — and generated prose is not one,
      // so it is pinned, the same on both steps since it is what the row is addressed by. It is an attribute of
      // the 'order' subject pinned above. Type is pinned to ENTITY_REF, which requires an Entity Type value
      // and is the only type for which the mapper sends that field.
      entityName: 'Event Parameter',
      create: { name: 'orderNumber', type: 'ENTITY_REF', entityType: 'order' },
      update: { name: 'orderNumber', type: 'ENTITY_REF', entityType: 'order' },
      reason: 'name must be an identifier, and entityType is kept only on an ENTITY_REF parameter',
    },
  ],
});
