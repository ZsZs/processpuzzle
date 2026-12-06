# base-replay – Track Replay Design and Implementation Plan

2026-12-05 · status: plan agreed, implementation started (see §9)

A generic, metadata-configured replay of **objects moving in a 2D plane**: their paths animated over time, with
static features, a reference direction and timed events. The first consumer is the SailRC business starter's race
replay (the SailRC race-replay concept, kept with the business starter); vehicles, people on a floor plan or players on a pitch are
the same problem with other data.

## 1. Decisions

| # | Decision | Reason |
| --- | --- | --- |
| D1 | A frontend library `base-replay-frontend` (`@processpuzzle/base-replay`), placed as the widget `track-replay`. No backend library | The replay reads data that already exists as base-entity objects. A new backend would only add a second storage path. |
| D2 | **Moving objects, not a general animation engine.** The core knows *actors* (timed positions), *features* (points, lines, polygons, optionally time-bounded), *directional series* (a direction, and optionally a magnitude, over time) and *events* | Covers boats, vehicles and people. Keyframing arbitrary properties is a different product. |
| D3 | **The frame of reference is pluggable:** `geo` (lat/lon, optional map tiles) or `planar` (x/y in metres) | The same clock, renderer and controls serve a regatta and a warehouse floor. |
| D4 | **Geo uses a local Mercator projection**: Web Mercator scaled by `cos(lat₀)` at the scene's origin | Map tiles align exactly, and distances near the origin come out in metres (about 0.1 % from the spherical Earth Web Mercator assumes, plus 0.03 % at 2 km or 0.1 % at 5 km from the origin: fine for animation, not for surveying). |
| D5 | **Data comes from base-entity**, in three ways: the widget queries entity types by RSQL through a mapping in its props; or a container binds collections to the same props; or a named `ReplaySceneLoader` that an application registers builds the scene itself | The query and the bindings cover metadata-only use. The loader is the escape hatch for a domain whose shape the mapping cannot express (e.g. a start line made of two marks). |
| D6 | **Canvas 2D, `requestAnimationFrame` outside the Angular zone.** Signals hold only control state | About 50 actors at 60 fps must not trigger change detection. ng-diagram is a node/edge editor and stays out. |
| D7 | **Interpolate at render time** (binary search with a cursor hint, then a linear blend). Heading comes from the data, or else from the direction of travel. A `resampleTrack` helper is offered but not required | Raw 1 Hz or coarser tracks animate smoothly without a precomputed payload. |
| D8 | **Extension through DI:** `provideReplayLayer` (drawn layers such as laylines or ranks) and `provideReplayGlyph` (actor shapes such as a hull) | Sailing adds drawing without forking the renderer. |
| D9 | **v1 scope:** viewer, map tile background, two-actor compare. Later: measure tool, video export, live mode, planar background image | Agreed 2026-12-05. |
| D10 | **No new third-party dependency.** Pan and zoom use our own transform matrix; tiles are plain `<img>` loads | Keeps the lazy chunk small. d3-zoom would bring the d3 selection model with it. |
| D11 | **Lazy widget** (`loadComponent`), with type-only exports of the component | Same as the calendar ([lazy registration](../widget-lazy-registration-plan.md)). |

## 2. Split between core and SailRC

| Core (`@processpuzzle/base-replay`) | SailRC business starter |
| --- | --- |
| Scene model, projection, interpolation, resampling | Entity definitions: `BoatTrack`, `Course`, `Mark`, `WindReading`, `Finding` |
| Playback clock, controls, scrubber, event timeline | Mapping props (or a `sail-race` loader) from those entities to a scene |
| Renderer, pan/zoom, follow, fit, selection | `boat` glyph (hull, heel-free), sail-number labels |
| Built-in layers: tiles, features, trails, actors, labels, direction arrow, compare | Layers: laylines, mark roundings, rank per leg, start-line countdown |
| Orientation "up = source of series X" (generic wind-up) | Wind estimate, which series is "wind", course axis |
| Two-actor compare: distance, bearing, separation along and across the reference direction | Interpreting the separation as gain/loss upwind |
| Generic synthetic scene generator (testbed, specs) | Synthetic race generator with sailing physics |
| Ports: `actorSelected`, `eventSelected`, `timeChanged`; inputs `seekTo`, `highlight` | Advisor debrief wired to those ports |

## 3. Model

Raw input (`ReplaySceneInput`, JSON-friendly; what the loaders produce):

```ts
{ frame: { kind: 'geo', origin?: LatLon } | { kind: 'planar' },
  timeRange?: { start, end },          // epoch ms; derived from the tracks when absent
  timeZero?: number,                    // shown as 00:00 (e.g. a race start); start of range by default
  actors:   [{ id, label?, color?, glyph?, points: TrackPoint[] | ColumnarTrack }],
  features: [{ id, kind: 'point'|'line'|'polygon', points: Position[], label?, color?, validFrom?, validTo? }],
  series:   [{ id, label?, convention: 'from'|'to', samples: [{ t, direction, magnitude? }] }],
  events:   [{ id, t, endT?, kind, label?, actorIds?, severity?: 'info'|'warning'|'error' }] }
```

- `TrackPoint` is `{ t, lat, lon, hdg?, spd? }` (the track-recording wire format) or `{ t, x, y, hdg? }`.
  `t` is epoch ms or an ISO string. `ColumnarTrack` is `{ t: [], lat: [], lon: [] }` (or `x`/`y`) for large tracks.
- `Position` is `{ lat, lon }`, `{ latitude, longitude }` (base-entity's `GEO_LOCATION` value) or `{ x, y }`.
- Directions are degrees clockwise from north (planar: from +y). `convention` says whether a series points to where
  the quantity *comes from* (wind) or *goes to* (current).

`buildScene(input)` validates the input, projects everything into metres, sorts the samples and stores the tracks as
typed arrays (`Float64Array` for time, `Float32Array` for x/y), giving a `ReplayScene`. It reports problems
(an actor without points, unsorted or duplicate times, an unknown position shape) as `SceneIssue`s rather than
throwing, so one bad track does not blank the replay. It also computes each actor's median sampling interval, which
drives the data-quality hint.

## 4. Runtime

```mermaid
flowchart LR
  P[props / bound collections] --> L[SceneLoader: entities / named loader]
  L --> B[buildScene]
  B --> S[ReplayScene]
  C[ReplayClock] --> R[ReplayRenderer + layers]
  S --> R
  V[ViewState: center, scale, rotation, follow] --> R
  U[Controls, timeline] --> C
  U --> V
  R -- hit test --> U
```

- **ReplayClock** (plain class, signals): `playing`, `speed`, `time` (published at about 10 Hz for the UI), `now()`
  (exact, for the renderer, from `performance.now()`), plus `play/pause/seek/setSpeed`. It stops at the end. Live mode
  later makes the end a moving bound.
- **ReplayRenderer** (plain class): it owns the canvas, device-pixel-ratio scaling, a `ResizeObserver` and the rAF
  loop. Each frame it computes a `ReplayFrame` (time, transform, actor positions, selection, highlight), then calls
  the layers in `order`. Hit testing returns the nearest actor within 12 px.
- **View**: world→screen is translate · rotate · scale. Pan by drag, zoom by wheel and pinch (pointer events). Three
  modes: free, follow an actor, fit the fleet (bounding box of current positions, eased). Orientation is `north-up`,
  `fixed` (an angle) or `series` (the mean source direction of a named series).
- **Built-in layers** (`order`): tiles 0, features 10, trails 20, compare 30, actors 40, labels 50, direction arrow 60
  (screen-space). Each layer can be toggled by its id from the `layers` prop.
- **Trails**: the last `trailSeconds` of each actor, drawn as a few alpha bands (one path per band), so the number
  of canvas state changes does not grow with the trail length.
- **Tiles** (geo only): `tileUrl` template, `tileAttribution` (always drawn), zoom level from the scale, the visible
  tiles taken from the rotated viewport's bounding box, an LRU image cache. OSM's public tile server is the default
  for development only; a production deployment names its own provider.
- **Compare**: two actors (A = the selection, B = picked through the compare control or by shift-click). Draws the
  line between them. The readout shows distance, bearing A→B, the speed of each, and the separation along and across
  the orientation series.
- **Timeline**: event markers under the scrubber, colored by severity. Clicking one seeks to `t − eventLeadSeconds`,
  highlights the event's actors for a few seconds, and emits `eventSelected`.

## 5. Widget `track-replay`

Props (presentation and data mapping; nothing here grants access, which stays with base-entity's own checks):

| Prop | Meaning |
| --- | --- |
| `loader` | `entities` (default) or the name of a registered `ReplaySceneLoader` |
| `scope` | A value substituted for `{scope}` in every query; usually bound (the race id) |
| `frame` | `geo` (default) or `planar` |
| `actorSource`, `featureSource`, `seriesSource`, `eventSource` | `{ entity, query, …attribute paths }` per kind, see §6 |
| `actors`, `features`, `series`, `events` | Bound collections used instead of querying, with the same mapping |
| `orientation`, `orientationSeries`, `orientationAngle` | View orientation |
| `background` | `none` or `tiles`; `tileUrl`, `tileAttribution` |
| `trailSeconds`, `speeds`, `initialSpeed`, `layers`, `eventLeadSeconds`, `height` | Presentation |
| `seekTo`, `highlight` | Inputs for linking (bindable): a time and actor ids |

Output ports: `actorSelected` (STRING), `eventSelected` (OBJECT), `timeChanged` (NUMBER; emitted on pause and seek
only, never per frame).

## 6. Entity mapping

Each source names a base-entity definition code and an RSQL query. The objects are read with
`DynamicEntityService(entity).findByQuery({ query, allPages: true })`. Attribute paths are dotted (`boat.sailNumber`).

- `actorSource`: `id` (default `id`), `label`, `color`, `glyph`, `points` (array or columnar, default `points`).
- `featureSource`: `id`, `label`, `kind` (or a fixed `fixedKind`), `points` (array, or one position for a point),
  `color`, `validFrom`, `validTo`.
- `seriesSource`: one object per sample. `t`, `direction`, `magnitude`, and `group`, which splits the samples into
  series (one series when absent). Plus `convention`.
- `eventSource`: `id`, `t`, `endT`, `kind`, `label`, `actorIds` (array or single id), `severity`.

Volume: 50 tracks × 3 h × 1 Hz is about 540 000 points. In JSON that is roughly 20 MB, which is acceptable
post-race, read once. The columnar form halves it. A dedicated track store remains possible behind a loader without
touching the widget.

## 7. Phases

| Phase | Scope | Done when |
| --- | --- | --- |
| 1 Scaffold + domain | Library and workspace wiring (§8); scene model, projection, `buildScene`, interpolation, resampling, clock, view math; synthetic scene generator | Specs cover projection accuracy, interpolation at, between and outside the samples, gaps, heading fallback, clock play/seek/end, fit and rotation math |
| 2 Renderer | Renderer, rAF loop, built-in layers, glyph and layer tokens, hit test, pan/zoom/follow/fit | Specs with a recording 2D-context fake; frame loop runs outside the zone |
| 3 Widget | Component, controls, timeline, compare readout, entity loader, bindings, named loaders, ports, registration, i18n (de/en/es/fr/hu), seed catalogue copy plus contract spec | The widget renders the synthetic scene; the loader maps entity objects; the contract spec holds the registration equal to the seed copy |
| 4 Tiles + compare | Tile layer with cache and attribution; compare layer and readout | Tiles align with projected features in a browser check |
| 5 Testbed | Base Replay page: overview plus samples placing the widget with the synthetic loader; README | Seen working in a browser |
| Later | Measure tool, video export (MediaRecorder → WebM), live mode, planar background image, e2e suite | — |

## 8. Workspace wiring

`tsconfig.base.json` paths · `nx.json` `release.projects` · root `package.json` scripts · `tools/scripts/release-js-lib.mjs`
PROJECTS map · `.github/workflows/{build,release}-base-replay-frontend.yml` · `sonar-project.properties` and a SonarCloud
project · testbed `project.json` (assets, i18n) and `app.config.ts` (`provideReplayWidgets()`) · widget seed catalogue
(`processpuzzle-testbed-widgets.yaml`).

## 9. As built

**Phase 1 (2026-12-05)**, branch `feature/base-replay/foundation`, uncommitted:

- Library `libs/js-shared/base-replay-frontend` registered in `tsconfig.base.json`, `nx.json`, root `package.json`,
  `release-js-lib.mjs` and the two GitHub workflows. Still to do for CI: a SonarCloud project
  `processpuzzle_base_replay_frontend` (the properties file is in place).
- Domain, in `src/lib/domain/`: `scene.types`, `build-scene`, `local-mercator`, `geometry`, `track` (bracket search with
  cursor, in-place sampling, travel headings, resampling), `series`, `replay-clock`, `view`, `entity-mapping`,
  `synthetic-scene`. 49 specs, 97.8 % statements; lint clean.
- Deviations from the plan: the Mercator error is 0.1 % from the sphere Web Mercator assumes plus the distance term, so
  D4 now says "animation, not surveying". `TrackPoint` also reads `x`/`y` per point, not only per track.
- Peer dependencies are Angular, Material, CDK, Transloco, base-entity and widgets; no third-party library.

**Phase 2 (2026-12-05)**, same branch, uncommitted:

- `src/lib/render/`: `replay-layer` (frame, layer and glyph contracts, `REPLAY_LAYERS` / `REPLAY_GLYPHS` multi tokens,
  `provideReplayLayer` / `provideReplayGlyph`), `builtin-layers` (features, trails, actors, labels, direction arrow; `arrow`
  and `dot` glyphs) and `replay-renderer`. 68 specs in total, 97 % statements, lint clean.
- Deviations from §4: the renderer does not own a `ResizeObserver` (the widget calls `resize(w, h, dpr)`, which keeps the
  renderer free of DOM observers) and it does not wire pointer events (the widget forwards drags and wheel to `panBy`,
  `zoomAt` and `hitTest`). While paused it redraws only after a change.
- A stale position (a gap of more than five median intervals, at least 5 s) is drawn at 45 % opacity. A track whose only
  interval is long has a long median and so is never flagged; that is deliberate, as there is no "normal" rate to compare to.
- Tiles (order 0) and compare (30) are not built in yet: phase 4 adds them as layers through the same contract.
- Not yet seen in a real browser; that happens with the widget in phase 3 and the testbed in phase 5.

**Phase 3 (2026-12-05)**, same branch, uncommitted:

- Widget `track-replay` (`feature/track-replay/`): `TrackReplayComponent` with the controls (play, scrubber, time against
  the scene zero, speed, fit, follow), the event timeline, drag and wheel, click-to-select, and the ports `actorSelected`,
  `eventSelected` and `timeChanged`. It is registered lazily through `provideTrackReplayWidget`, and the public API exports
  `provideReplayWidgets`.
- Data: `ReplayDataService` builds the input from bound collections, from base-entity queries (`{scope}` substituted, every
  page read, an empty result is no objects, a real error fails the load), or from a named `ReplaySceneLoader`, registered with
  `provideReplaySceneLoader`.
- Translations in en, de, es, fr and hu under the `base_replay` scope; the testbed copies them to its assets.
- Seed catalogue: the `track-replay` entry is generated from `TRACK_REPLAY_DEFINITION`, so the two copies match. Two existing
  tests that list the seeded widgets now include it: `DefaultWidgetLoaderTest` (Java) and `widget-contract.spec.ts`.
- Testbed: `/base-replay` page placing the widget through `pp-widget-host` with a generic synthetic fleet; provider in
  `app.config.ts`; route in `app.routes.ts` (titled, so it is in the route-list spec); i18n asset copy in `project.json`.

Checks: base-replay 107 specs and lint (0 errors, 0 warnings); base-widget-frontend 426 specs; testbed 171 specs; Java
`DefaultWidgetLoaderTest` passes; testbed production build compiles, with the widget's component in its own lazy chunk.

Gaps, to close before phase 4: the widget is verified with a fake canvas and DOM specs, not in a browser; the
`ReplayDataService` paging and the widget's pointer handling are covered only by unit tests; no Sonar project yet;
`provideTranslocoTesting` specs use the library's own English keys, so a missing key shows up only in the browser.

**Phase 4 (2026-12-05)**, uncommitted on the same branch:

- Map background: `tile-math` (zoom from the view scale, covering tiles, and the canvas matrix that places a tile
  image under the view, rotation included), `TileCache` (requests a tile once, keeps failed tiles failed, evicts
  least recently used past 256), and `tilesLayer` (order 0) with `attributionLayer` (order 70). Enabled by the widget's
  `background: tiles`, `tileUrl` and `tileAttribution` props; off by default, so nothing is fetched unless asked.
- Two-actor compare: `compareAt` (distance, bearing, both speeds, and along/across a reference axis from the orientation
  series) and `compareLayer` (order 30, a dashed line to the compared actor). Shift-click on a second object sets it; a
  plain click selects and clears the comparison. The readout is a DOM list updated from the clock's published time.
- Deviations from §4: a tile that is still loading leaves its place empty instead of drawing a parent tile, so a slow
  server shows the background, not a blurred guess. Map tiles use OpenStreetMap by default for development only, as the
  plan said; an application in production names its own provider.
- Checks: 131 replay specs, lint clean; testbed 175 specs; the pre-push checks pass. The tile alignment is tested
  against the projection (a tile image lands where its metres are, unrotated and rotated).

Not done: a browser check. Tile alignment and the shift-click path are verified in unit specs only; the pointer
selection is covered in jsdom only by its readout, not by a real click on a real canvas.

