# Generic entity creation initialization

## Status

The first implementation slice adds a declarative, atomic `lifecycle.onCreate` operation to entity
definitions. It is intentionally narrower than arbitrary JavaScript or event listeners:

1. Define a `source` attribute path and `target` attribute code.
2. Resolve the source through existing entity references.
3. Copy the resolved value into the target before validation and persistence.
4. Save the record and publish the ordinary creation events.

Example:

```yaml
code: lap
name: Lap
lifecycle:
  onCreate:
    - source: race.registrations
      target: participants
```

This means that a newly created `lap` follows its `race` reference, reads the race's
`registrations` value, and stores that value in `participants`. The value is a snapshot; later
changes to race registrations do not update existing laps.

## Embedded items

`lifecycle.onCreate` is also honored by embedded components, such as a lap embedded in a race. The
initializers of an embedded type run for each item that is new to the stored payload, whether the
owning record is created or updated. An existing item, identified by its `id`, is left as it is.

A source path is always resolved from the top-level record being saved. So a lap configured with
`source: registrations` copies a list of references that a path reaches from the race. When the
referencing records are standalone, the source is the inverse form `inverse:<entity>.<reference>`: the
records of that entity whose single-valued reference names the root record. For example,
`source: inverse:sailrc-race-registration.race` on a lap collects the registrations of its race. A race
being created has none. Only visible, non-retired records are collected. The referencing records are collected once per save, and a source naming an embedded entity is rejected, since such
an entity has no records of its own. An inverse source can only fill a multi-valued embedded collection.

When the target is
a multi-valued embedded collection and the source is a multi-valued reference, each referenced record
becomes one item that holds the reference. The target item type must have exactly one reference to the
source's type; otherwise the save is rejected. Snapshot fields of created items are filled in.

## Mapping the records of a collection

When the target is a multi-valued embedded collection filled from records, `map` says which attribute of each
record fills which attribute of the new item. Its keys are attributes of the item; its values are attribute paths on
the record, or `$id` for the record's own id. Paths may follow single-valued references:

```yaml
lifecycle:
  onCreate:
    - source: inverse:sailrc-race-registration.race
      target: participants
      map:
        registration: $id
        sailNumber: boat.sailNumber
```

Each key must exist on the item, each path segment must exist on the current type, and intermediate segments must be
single-valued references. The path's final value and target must hold the same kind of value (a reference takes a
reference to the same type, or `$id`). Reference snapshots are used when they contain the next path segment; otherwise
the referenced record is resolved in the normal organization scope. A map on a single-valued or non-embedded target is
rejected. Unmapped attributes stay empty, and a null source value is skipped. Without a map, each item only references
its record.

## Scope and safety

The operation is metadata-driven and does not mention SailRC concepts. The definition validator
rejects blank or malformed source paths, unknown target attributes, and targets that are not references.
Intermediate path segments must be single-valued references. Resolution is bounded to prevent
unbounded traversal and uses the normal entity visibility and organization scope.

Initialization is executed in the create transaction. A missing source record or a resolution
failure rejects the create instead of creating a partially initialized record. The submitted target
value is replaced by the initialization result so clients cannot silently create a record with a
different relationship set.

## Deliberately deferred

- state-machine actions for transition-specific behavior;
- post-commit event automations;
- arbitrary or tenant-authored JavaScript;
- transforms between different reference types;
- synchronization after the source record changes.

## Implementation plan

- [x] Add the API and metadata model.
- [x] Validate source path shape and target compatibility against the entity definition.
- [x] Resolve and apply paths during entity creation.
- [x] Add focused unit tests for valid copies and missing references.
- [x] Add a SailRC-independent fixture/example in this document.
