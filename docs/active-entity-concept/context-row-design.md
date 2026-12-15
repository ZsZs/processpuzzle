# Context rows – a second level of context

2026-12-15 · extends the *context object* (`canContextObject`) of [working-context-spec.md](working-context-spec.md)

A **context object** is an aggregate you pick once; the lists of its embedded parts are then about that object only
(`<aggregate>/<id>/<part>/list`). A **context row** is the same idea one level down: one *row* of an embedded part, picked
while the level above is the context. The parts that row embeds are listed below it, and only its own
(`<aggregate>/<id>/<part>/<row key>/<its part>/list`).

Nothing is domain-specific. The testbed demonstrates it with `Demo Root` → `Demo Component One` → `Demo Detail`; a regatta
application would use `Race` → `Lap` → `Participant`, `Field`, `Start`, `Finish`.

## Declaring it

One flag, on the embedded entity: `canContextObject: true`. On a stand-alone entity it makes the entity a context object; on
an embedded one, a context row. The embedded entity must name its owner (`componentParents`) and embed parts of its own, or
there is nothing to list below the row. Backend and frontend accept the flag on embedded definitions; no other declaration is
needed — the context, its parent and its URL are derived from the descriptors.

## What the URL looks like

| URL | Means |
| --- | --- |
| `demo-root/<id>/demo-component-one/list` | the rows of the part, to choose from |
| `demo-root/<id>/demo-component-one/<row key>/demo-detail/list` | the details of that row |
| `demo-root/<id>/demo-component-one/<row key>` | lands on the row's first part |
| `demo-root/<id>/demo-component-one/unknown/demo-detail/list` | "the row I last used in this root" |

The row key is the row's `referenceIdField` value (its name, in the demonstration), as in the embedded form URLs. `unknown`
resolves to the row last picked in the same owner, or — with none, or one that is gone — to the part's list, which remembers
where the user was heading and continues there once a row is chosen. Rows are remembered **per owner**: the lap picked in one
race is not offered in another.

## How it behaves

- It is a working context named after its entity (`demo-component-one`), with `parent` = the owner's context and `row: true`.
  The status bar shows it as a crumb after the owner's.
- Picking another owner drops the row — it belonged to the owner being left — and lands on the part's list to choose again.
  Picking another row keeps the kind of part being listed. Clearing the row leaves the owner active.
- The row is read from the owner's payload, so it has no store, no state machine and no "Open" menu item: its form is the
  embedded form inside the owner. The picker offers the owner's rows.
- Saving keeps working as for any embedded part. Persistence of the context row itself is the URL plus localStorage, as for
  every context.

## Where it lives

| Piece | Where |
| --- | --- |
| flag on embedded entities | `BaseEntityDescriptor.canContextObject`, backend `EntityDefinitionValidator` |
| routes | `embeddedChildRoute` mounts a bare `:entityId` branch (`contextRowRoute`) for a child with `contextRow` |
| guard | `contextRowGuard` — resolves `unknown`, remembers existing rows, forgets stale ones |
| service | `WorkingContextService.ensureContextRow`, `candidates`, `scopeOf`; `active` reads rows from the owner |
| picker, crumbs, list button | read `candidates()`; `onSetActive` uses the row key |

## Not covered yet

- **Reference contexts** (the entities are stand-alone and point at the context with `race` / `lap` attributes): a list route
  would filter by *several* contexts (`filterByContext` as a list) and a picker would filter its candidates by the parent's id.
  The levels, `parent` and the status bar are shared; only the narrowing is new.
- An embedded entity with several owners is a context row of whichever owner is already a context, else of its first.
- Existing databases keep their seeded definitions (seeds are create-only): the testbed's `Demo Component One` gains the flag
  and its `details` only on a fresh database.
