# Model map: plan

A read-only visual map of the dependencies in a business model: entities, rules, state machines, events,
workflows, documents and widgets. Layout is adjustable and saved. The map can be filtered by element type
and focused on one element's connections.

**Estimate:** about 3-4 weeks for one developer. Roughly 40% is the standard modeler shell, which pays back
with the next modeler. The riskiest part is gathering cross-feature references, not drawing the graph.

## Starting point

- There is no shared modeler layer. `base-state-frontend` and `base-workflow-frontend` each own their canvas,
  node and edge components, selection service, properties panels and layout services. Files such as
  `edge-routing-options.ts` and `edge-routing-menu.component.ts` are near-copies.
- Layout is already separate from the model: state has `/diagrams/{entityName}`, workflow has
  `/workflow-diagrams/{workflowId}`. With no saved layout the modeler falls back to Dagre (both libs) or
  ELK (state).
- Workflow already filters: `modeler-layer-toggles` removes layers in the converter, so the layout re-ranks
  what remains. Element-type filtering reuses this.
- Feature libs must not depend on each other (see "Feature libs: no compile deps"). The cross-feature map
  therefore cannot live in any one feature lib. `design` sits above all of them and is its natural home.
- There is no single list of cross-feature references. Some are explicit fields (rule `context`, state
  machine `entityName`, workflow task artifacts, entity attributes pointing at an entity or document). Event
  links go through the `base-event` catalog.

## Phase 0 - Standard modeler shell (~1 week)

**Location:** the `design` library, its original target. **Isolation:** the shell is built and proven
beside the existing modelers, which stay untouched until the proof of concept works.

- Layout regions: toolbar, tools/palette panel, canvas, property panel, filter bar. Regions are slots; side
  panels are collapsible.
- The shell knows nothing about any feature. It defines contracts only: a canvas slot, a property-panel
  contract (title, content for the selected node or edge, read-only flag) and a filter contract (element
  kinds, toggles, focus).
- Generic parts are written new in `design`, not extracted from the feature libs: edge-routing menu,
  selection service, legend, type filters, Dagre layout service, and the "saved layout, else auto layout"
  load logic. Copying them is deliberate while isolated; deduplication happens at migration.
- The existing modelers (`base-state-frontend`, `base-workflow-frontend`) are not modified in this phase.
- The first consumer is the model map (Phases 1-2). It is the proof of concept for the shell.

### Migration of existing modelers (after the proof of concept, separate PRs)

Only when the map has shown the shell works. One modeler at a time, workflow first (it has filters and a
legend), state second.

**Constraint:** `design` depends on the feature libs, so a feature lib cannot import the shell without a
cycle.

**Decision:** the feature libs define the feature-specific modeler parts and `design` composes the full
modeler from them.
- A feature lib exports its canvas, node and edge components, palette items, property panels and filter
  definitions, plus its data access. It does not host a modeler page itself.
- `design` owns the shell and fills its slots with the feature's parts. The modeler tabs and pages that
  compose them (e.g. `workflow-modeler-tab`) move up into `design`.
- The same split gives element-specific modelers: a feature can contribute the parts for one element kind
  (say a rule or a calculation), and `design` can compose them into a focused modeler, or into the model
  map's property panel and "open in designer" target.
- Feature libs depend neither on `design` nor on each other, and no new library is needed.

Consequence: a feature's parts must work without the feature's own host (inputs and outputs only, no
reaching into a parent). Hold that rule while the shell is built; the map's contributors (Phase 1) follow
the same slot-style contract.

## Phase 1 - Reference extraction (~1 week)

A `ModelReferenceContributor` interface, the same pattern as entity tab contributors. Each feature
contributes `nodes()` and `edges()`, typed by `{ kind, key, label }`. Features register contributors and
`design` collects them, so the no-compile-dependency rule holds.

Links, in the order they are added (start with entity, rule, state, event):
- entity -> entity (relations, embedded components)
- entity -> document
- rule -> entity (via `context`)
- state machine -> entity
- state machine, rule, workflow -> event
- event -> workflow start
- workflow task -> entity / document artifact
- widget -> event / entity

Links that can only be found by parsing expressions (e.g. entity names inside rule expressions) are out of
v1 and listed as a known gap.

## Phase 2 - Map view (~1 week)

- Converter: contributors -> ng-diagram model. One generic node component, icon and colour by kind.
- Layout: automatic Dagre by default; nodes are draggable; "Save layout" persists positions.
- Filters: by element type (layer-toggle pattern) and **focus mode** - a selected node shows its N-hop
  neighbourhood (default 1, adjustable) with a "show all" reset. The default view is filtered, not
  "everything".
- Property panel: read-only summary of the selection with an "open in designer" link.

## Phase 3 - Layout persistence (~2-3 days)

Layout per organisation and per view (full map or saved filter set). A small resource modelled on the state
diagram layer: nodes keyed by `kind:key`, stale rows ignored and pruned on save. Backend owner is an open
decision (see below). Cosmetic only: saving a layout never touches model data.

## Phase 4 - Polish (~2 days)

Route and entry under Designer Tools, i18n, e2e (filter, focus, save layout).

## Decisions and risks

1. **Layout backend.** New endpoint in `base-app` (tenant-neutral, holds workspace metadata), or browser
   local storage for v1? Local storage saves ~3 days but layouts are not shared.
2. **Migration route** (Phase 0): decided - feature libs export parts, `design` composes them.
3. **Scale.** Hundreds of nodes are possible; filtered default view and focus mode are the mitigation.
4. **Reference coverage.** The map is only as complete as the contributors; each missing link is one
   contributor, not a redesign.
