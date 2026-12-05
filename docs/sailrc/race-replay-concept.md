# Race Replay — Concept

Race replay as an animation of the traced boat paths, offered in the SailRC business starter.

Status: draft, 2026-11-21 (first target decided: post-race replay)

---

## 1. Goal

Let sailors, clubs and spectators watch a finished race as an animation: boats moving along their traced paths, with the course, wind and key events shown. The replay shares its data with the race advisor (see `race-advisor-concept.md`), and the two features link to each other.

The replay is built as a **generic platform widget (track replay)**, configured by metadata. Sailing is the first configuration; the same widget can later show vehicles or other moving objects.

## 2. Scope

**First version (post-race replay, viewer only):**
- Play, pause, speed control, scrubber
- Boats with names/colors, fading trails
- Course: marks, start line, wind arrow
- Timeline with events from the analysis layer
- Follow-a-boat and fleet-fit zoom
- Embeddable in club pages

**Later:**
- Live mode (same renderer, clock set to "now") for spectator tracking
- Analysis tools: measuring distances, comparing two boats side by side
- Video export for sharing

## 3. Decision: no ng-diagram for the replay

ng-diagram is already used in the frontend. As far as known, it is a node-and-edge diagram library where nodes are Angular components. It stays the right tool for workflow and entity diagrams, but not for the replay:

- **Update rate:** about 50 boats moving 30-60 times per second; one component per boat would trigger change detection and DOM updates on every frame.
- **No geometry model:** the replay needs meter coordinates, wind-oriented rotation, interpolation, trails, heading and a time-driven clock.
- **Editing overhead:** dragging, connecting and snapping are not needed in a viewer.

Caveat: this is based on general knowledge of the library. Check its documentation for a canvas or custom-layer mode before finally deciding.

## 4. Architecture

```mermaid
flowchart TD
    D[Replay payload - resampled tracks, course, wind, events]
    C[Playback clock - signal]
    R[Canvas renderer - requestAnimationFrame, outside Angular zone]
    U[Controls - play, speed, scrubber, layers, selected boat]
    T[Event timeline]

    D --> R
    C --> R
    U --> C
    U --> R
    D --> T
    T --> C
```

### 4.1 Rendering
- **Canvas 2D**, driven by `requestAnimationFrame`, running outside the Angular zone so animation frames never trigger change detection. WebGL (for example deck.gl's trips layer) only if the scale goes far beyond about 50 boats.
- **Course view without map tiles as the default:** marks, start line and boats drawn in a plain 2D view, rotated so the wind comes from the top, as in professional regatta replays. This makes tactics easier to see than a north-up map.
- **Optional tile background** (OpenStreetMap or OpenSeaMap) as a layer.
- **Pan and zoom** with a simple transform matrix; a small library such as d3-zoom can help.

### 4.2 Playback model
- One central clock (an Angular signal) drives everything: play/pause, speed from 1x to 60x, scrubber position.
- Tracks are resampled to a fixed rate (for example 1 Hz) on load; positions are interpolated between points, so low-rate tracks still animate smoothly. Heading is derived from the direction of travel.
- Fading trails show recent history; trail length is configurable.
- Angular signals hold only the control state (play state, speed, scrubber, selected boat, visible layers). The render loop reads the current time from the clock and does not go through the component tree.

### 4.3 Overlays
- Wind arrow from the wind estimate or the wind devices; laylines, mark roundings, start line with countdown.
- Timeline under the scrubber showing analysis events: tacks, rule situations, advisor findings.
- Position or rank indicator per leg.
- Follow-a-boat mode and fleet-fit zoom.

## 5. Link to the race advisor

- Clicking a finding in the advisor's debrief jumps the replay to that moment and highlights the boats involved.
- Events from the analysis layer appear as markers on the replay timeline.
- Both features read the same raw tracks and the same wind estimate, so there is one source of truth.

## 6. Data and performance

- 50 boats at 1 Hz over 3 hours is about 540,000 points. This is fine as typed arrays in the browser.
- Deliver one compact per-race payload through a dedicated replay endpoint instead of many entity queries.
- Raw points stay untouched in storage, as in the advisor design; the replay endpoint returns the resampled version.
- Because the first version is post-race only, everything can be precomputed: the resampled payload is built once when the `Race` reaches `FINISHED` (the same state change that triggers the advisor's debrief) and cached, so playback needs no server work. The time range is fixed, which keeps the scrubber and timeline logic simple.
- Live mode stays possible later: the renderer only reads a clock and a payload, so a growing payload with the clock set to "now" would feed it without a redesign.
- For low sampling rates, interpolation keeps the animation smooth, but the replay should show a data-quality hint where tracks are coarse.

## 7. Platform fit

- **Widget:** implemented as a platform widget and embedded through the widget-embedding mechanism, so clubs can place it on their pages.
- **Metadata-driven:** the definition names the track entity, the course entity, the layers to show and the event sources, so the widget stays free of sailing-specific code.
- **Sharing:** embedding plus later video export (recording the canvas to WebM) gives sailors something to share, which also works as marketing for the platform.

### Definition sketch (draft)

```yaml
replay:
  key: sail-race-replay
  version: 1
  source:
    tracks: { entity: BoatTrack, scope: race }
    course: { entity: Course, scope: race }
    wind:   { entity: WindReading, scope: race, optional: true }
    events: { entity: Finding, scope: race, optional: true }
  view:
    orientation: wind-up        # wind-up | north-up
    background: none            # none | osm | openseamap
    resample_hz: 1
    trail_seconds: 60
  playback:
    speeds: [1, 5, 15, 30, 60]
  layers: [boats, trails, course, wind, laylines, events]
```

## 8. Open decisions

Decided:
- **First target: post-race replay.** Live tracking is deferred, which avoids ingest, latency, dropped connections and real-time scaling.

- **2026-12-05, refined:** the reusable part is the core library `@processpuzzle/base-replay` (widget
  `track-replay`), for generic moving objects in a geo or planar frame, fed from base-entity objects. It has no new
  backend. v1 adds the map tile background and the two-actor compare; the measure tool and video export come later.
  ng-diagram is not used. The split, model and phases are in the core
  [track replay plan](../replay/track-replay-plan.md).
- The `source` block of the definition sketch above becomes the widget's mapping props (`actorSource`,
  `featureSource`, `seriesSource`, `eventSource`, with `{scope}` = race id), or a `sail-race` scene loader in this
  starter. `wind-up` becomes `orientation: series` with the wind series.

Left to this starter: the entity definitions, the mapping or loader, the `boat` glyph, and the laylines, rounding,
rank and countdown layers.

## 9. Suggested build order

1. Replay payload endpoint (resampled tracks, course, wind).
2. Canvas renderer with the playback clock: boats, trails, course.
3. Controls: play/pause, speed, scrubber, follow-a-boat.
4. Wind arrow and wind-up rotation.
5. Event timeline, linked to the advisor's findings.
6. Widget packaging and embedding.
7. Video export and live mode as later steps.
