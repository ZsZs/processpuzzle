# @processpuzzle/base-replay

Angular library of the **base-replay** feature: a generic viewer for objects moving along recorded paths, with a clock,
an event timeline, the course drawn under the objects and an optional map background. It is placed in an application
as the `track-replay` widget. It has no backend of its own: it reads base-entity objects, or objects the page binds.

The first consumer is the SailRC business starter (a race replay). The library knows nothing about sailing; the boat
shape, the laylines and the race rules belong to the starter, and reach the library through its extension points.

## Concepts

| Term | Meaning |
| --- | --- |
| **Actor** | A moving object with timed positions: a boat, a vehicle, a person. |
| **Feature** | A point, line or area drawn under the actors, optionally valid only for a time range. |
| **Series** | Samples of a direction over time, such as a wind or a current. It can orient the view and shows in the direction arrow. |
| **Event** | A timed marker on the timeline, with a severity. Selecting one seeks to it and highlights its actors. |
| **Frame** | `geo` (latitude and longitude, with map tiles) or `planar` (x and y in metres, for a floor plan or a pitch). |

## Data

The widget takes its objects in one of three ways, per source (actors, features, series, events):

- **Bound collections**: a page or document binds an array to the `actors`, `features`, `series` or `events` input.
- **Queries**: `actorSource`, `featureSource`, `seriesSource` and `eventSource` name a base-entity definition and an RSQL
  query. `{scope}` in the query is replaced by the `scope` prop, typically bound to the id of the race or trip. Attribute
  paths map the entity's fields onto the replay's fields.
- **A scene loader**: `loader` names a `ReplaySceneLoader` the application registered with `provideReplaySceneLoader`,
  for a domain the mapping cannot express.

Base-entity applies its own checks to every query; the widget grants no access.

## Extension points

- `provideReplayLayer` adds a layer drawn over or under the built-in ones, by `order`. A layer with a built-in's id
  replaces it.
- `provideReplayGlyph` adds an actor shape, selected by the actor's `glyph` attribute.

## Translations

Scope `base_replay`, registered with `alias: 'base_replay'` (see `BASE_REPLAY_TRANSLOCO_ALIAS`). The files are in
`src/assets/i18n/base_replay` and are copied by the consuming application.

## Layers

| Folder | Contains |
| --- | --- |
| `src/lib/domain/` | The scene model, `buildScene`, projection, interpolation, the playback clock, view math, entity mapping and the data service |
| `src/lib/render/` | The layer and glyph contracts, the built-in layers and `ReplayRenderer`, which draws on a 2D canvas |
| `src/lib/feature/track-replay/` | The `track-replay` widget: the component, controls, timeline and registration |

`domain` has no Angular rendering code and `feature` builds on the other two, never the reverse.

## Status

The viewer, the data layer, the controls, the timeline, the map background (`background: tiles`), the two-actor
compare and the widget are built. Still to come: a check in a real browser. The plan and its phases are in
[docs/replay/track-replay-plan.md](../../../docs/replay/track-replay-plan.md).
