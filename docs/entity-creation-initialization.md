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
