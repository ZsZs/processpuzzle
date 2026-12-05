# Concept: Sailor Track Recording (SailRC Business Starter)

Status: draft, 2026-11-24

## 1. Goal

Every sailor records their own GPS track with their own phone or tablet during a race. The tracks are collected on the ProcessPuzzle platform and feed:

- **Race replay**: post-race animation of the boat paths (live tracking is out of scope for now).
- **Race advisor AI**: tactical advice derived from the traced path.

Tracking has to be armed for each participant before the race starts, with minimal effort for the sailor and for the race organiser.

## 2. Scope

In scope:

- Mobile app (Capacitor wrapper around the existing Angular app) with a background GPS recorder.
- Check-in and "armed" state per participant, with a readiness overview for the organiser.
- Local buffering and chunked upload of tracks.
- Backend ingest, storage and retrieval of tracks.
- GPX import as a fallback.

Out of scope (for this iteration):

- Live tracking and live leaderboards.
- Wind data and course-mark detection.
- Replay and advisor logic themselves (only the data they need).

## 3. Key design decisions

| # | Decision | Rationale |
|---|----------|-----------|
| D1 | Capacitor wrapper from the start, no PWA step | Browsers suspend GPS when the screen locks, especially on iOS. A race track must survive a pocketed phone. |
| D2 | **Arm = start recording.** Race start, finish and roundings are only markers on the timeline. | No remote "start" signal is needed. The pre-start approach is captured too. A late joiner or a restarted phone loses nothing. |
| D3 | Record locally first, upload later | Mobile coverage on the water is unreliable. Uploads must never block recording. |
| D4 | Use GPS timestamps, not the phone clock | All tracks align in the replay and in the advisor's analysis. |
| D5 | Sampling rate is configurable (default 1 Hz) | Configured per race or field. Not decided yet, so it is a parameter. |
| D6 | Recorder hidden behind a `TrackRecorder` interface | The plugin can be swapped (community plugin vs. commercial one) without touching the UI. |

## 4. Process flow

1. **Participant registration:** the sailor is already a Participant of the Race.
2. **Check-in:** the sailor opens the race (link or QR code), taps "I'm racing", and the device binds to their Participant record. Permissions (location "Always", notifications) are requested and a GPS test runs.
3. **Armed and recording:** the recorder starts and the app shows "recording, waiting for start". The device reports a heartbeat (fix quality, battery, buffered points).
4. **Readiness list (organiser):** shows per participant: not checked in / checked in / GPS OK / recording. The organiser can chase missing boats before the start.
5. **Race events:** start and finish come from the Race (state or workflow). They are stored as timeline markers and are not needed on the device to keep recording.
6. **Stop:** the sailor taps "stop", or the app offers to stop after the race is finished. The recorder shuts down and the final flush begins.
7. **Upload:** chunks are uploaded when the app is in the foreground with coverage, retried until the server acknowledges everything.
8. **Trimming:** the replay and the advisor read the track within the race window (start minus margin to finish plus margin). The raw track is kept.

Failure cases to handle:

- Phone restarts or the app is killed: resume the recording on next launch and record a gap marker.
- GPS lost: record the gap, keep the rest.
- Upload interrupted: resume from the last acknowledged sequence number.
- Sailor forgets to check in: organiser can see it in the readiness list. A GPX upload is possible afterwards.

## 5. Architecture

### 5.1 Frontend (Nx monorepo, Angular signals-first)

- `track-recorder` library: `TrackRecorder` interface and the `CapacitorTrackRecorder` adapter.
  - `start(raceId, participantId, config)`
  - `stop()`
  - `status` as a signal (idle, armed, recording, error, gap)
- `track-buffer` library: local append-only store of points (SQLite or Filesystem) with the "last uploaded seq" cursor.
- `track-sync` service: builds chunks, uploads them, retries idempotently.
- UI: check-in page, armed/recording status view, organiser readiness list.
- Mobile shell: a thin Capacitor project (`cap add android` / `ios`).

### 5.2 Plugin options

- `@capacitor-community/background-geolocation`: free, watcher with Android foreground service and iOS background location. No persistence, so the buffer is our own. Planned as the first implementation.
- Transistorsoft `capacitor-background-geolocation`: robust, built-in SQLite buffer and sync. Android release builds may require a paid license (check current terms).

### 5.3 Backend (Spring Boot / Spring Modulith, hexagonal)

- New module `track`:
  - Inbound port `TrackIngest` (REST adapter).
  - Inbound port `TrackQuery` (for replay and advisor).
  - Outbound port `TrackStore` (storage adapter).
- Race and Participant stay in the existing entity layer. The track module references them by ID.

### 5.4 Authentication

The mobile app must log in against Keycloak:

- Authorization Code flow with PKCE via the system browser and a custom-scheme or app-link redirect. `keycloak-js` redirects are unreliable in a WebView.
- Tokens are stored in secure device storage.
- No uploads in the background with a possibly expired token. Upload when the app is in the foreground and the refresh token is valid.

## 6. Data model

### 6.1 Track point (device and wire)

| Field | Notes |
|-------|-------|
| `t` | GPS timestamp, epoch ms (UTC) |
| `lat`, `lon` | degrees |
| `acc` | horizontal accuracy, meters |
| `spd` | speed over ground, m/s (if available) |
| `hdg` | course over ground, degrees (if available) |

### 6.2 Storage (proposal)

Tracks are high-volume. At 1 Hz, 3 hours and 40 boats, one race is about 430,000 points. Therefore:

- No row per point.
- One row per uploaded chunk in a dedicated `track_chunk` table: `raceId`, `participantId`, `deviceId`, `seq`, `pointCount`, `firstT`, `lastT`, `payload` (compressed array of points).
- Unique key `(participantId, deviceId, seq)` makes re-uploads idempotent.
- Derived, simplified paths (for map display) are computed on demand or cached.

Open question: model through the generic EAV/JSONB entity layer or as a dedicated table. A dedicated table is recommended because of the volume and the write pattern.

### 6.3 Timeline markers

Race start, finish, roundings and device gap markers are stored as events keyed by race and time, so they can be shown in the replay and used for trimming.

## 7. API (draft)

- `POST /races/{raceId}/participants/{participantId}/checkin`: bind the device, returns the recording config (sampling rate, race window hints).
- `POST /races/{raceId}/participants/{participantId}/heartbeat`: status for the readiness list (optional, best effort).
- `POST /races/{raceId}/participants/{participantId}/tracks`: body with `deviceId`, `seq`, `points[]`. Response contains the highest acknowledged `seq`.
- `GET /races/{raceId}/tracks`: tracks for all participants, optional window and simplification parameters.
- `POST /races/{raceId}/participants/{participantId}/tracks/gpx`: GPX import.

Authorisation: a sailor may write only their own participant's track. Organisers may see readiness. Visibility of tracks to other participants is configurable per race.

## 8. Privacy and visibility

Tracks reveal where people sail and when. Therefore:

- Sailors are told at check-in what is recorded and who can see it.
- Visibility (organiser only, participants of the race, public) is a race setting.
- Deletion of a track on request must be supported.
- The recorder only runs between check-in and stop, never outside a race context.

## 9. Platform requirements

- **Android:** `ACCESS_BACKGROUND_LOCATION`, foreground service with a persistent notification, possible battery-optimisation exemption on some vendors' devices.
- **iOS:** "Always" location permission, the location background mode, clear usage strings that explain the race-tracking purpose for store review.
- **Distribution:** Android pilots via sideloaded APK, iOS via TestFlight (paid Apple developer account, Mac with Xcode required).

## 10. Testing

- Device tests with the screen locked and the phone in a pocket: walking, cycling, driving.
- Offline test: airplane mode for a full recording, then upload.
- Kill and restart test: resume and gap marker.
- Synthetic fleet generator (known ground truth) for backend and replay tests.
- On-water test with a few boats before store builds.

## 11. Roadmap

1. `TrackRecorder` interface, Capacitor adapter and local buffer. Screen-locked field test.
2. Check-in, armed UI and organiser readiness list.
3. Chunked upload endpoint and track storage in the `track` module.
4. Keycloak PKCE login in the mobile app.
5. GPX import fallback.
6. On-water pilot with a few boats, then store builds.

## 12. Open questions

- Sampling rate default and limits (battery vs. detail).
- Dedicated table vs. generic entity layer for tracks.
- Visibility defaults for other participants' tracks.
- Retention period for raw tracks.
- Which plugin to commit to long term, based on the field test results.
