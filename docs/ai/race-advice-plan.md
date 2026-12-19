# Race advice – post-race AI debrief (plan)

2026-12-19 · status: phases 1, 2a and 2b built; 3–5 not started · open decisions in §8

After a race is closed, a sailor asks the AI: what mistakes did I make, where did I lose most time, what should I do
next time. The data is the track records of the whole fleet. The goal is to reuse the existing assistant
(`base-ai-backend`, the chat panel in `base-ai-frontend`) and change only the **topic** and the **API surface**.

## 1. Decisions

| # | Decision | Reason |
| --- | --- | --- |
| D1 | The assistant becomes **topic-driven**. Design work is the first topic (`design`), race advice the second | `DesignAssistant` hard-wires only two things: the system prompt + `DraftTools`, and the `definition-designer` role check. Everything else (model per organization, quota, audit, sessions, SSE, panel) is generic |
| D2 | **The model does not crunch numbers.** A deterministic analyzer computes findings; the model selects, explains and advises through read-only tools | Fleet tracks at 1 Hz do not fit a prompt, and models are unreliable at geometry |
| D3 | base-ai knows topics **by name only** | Same principle as [recognition refinement](boat-recognition-design.md): base-ai knows nothing about its usage |
| D4 | The port is in `processpuzzle-core`; the sailing topic and analyzer live in the **SailRC business repo** | Sailing words stay out of core, as for [base-replay](../replay/track-replay-plan.md) §2 |
| D5 | The sailor's identity comes from the session, **never from a model argument** | A prompt injection must not be able to read another boat's data |
| D7 | **Pre-processing is pluggable, per domain.** The platform fixes only the *result* (`Analysis`), not the pipeline; the generic topic serves race, CRM or anything else | A CRM starter's pre-processing shares nothing with GPS track handling |
| D6 | Findings are emitted as **replay events**, so a chat citation can seek the replay | `base-replay` already has `events` with severity and a `seekTo` input |

## 2. Today

- `DesignAssistant.respond` runs one turn: quota check, history, model client of the organization, `SYSTEM_PROMPT`,
  `DraftTools`, streamed reply, audit, quota record.
- `DraftTools.guarded` checks `caller.mayDesign()` and the per-turn call cap.
- `AssistantEndpoint` (`POST /organizations/{orgKey}/assistant/turns`, SSE) takes `message` and `sessionId`.
- `AuthoringAssist` already has a per-task participant port (`AuthoringAssistParticipant`) – the model to follow.

## 3. Topic port (core + base-ai) — built 2026-12-19, phase 1

```java
// processpuzzle-core, package core.assist
public interface AssistantTopic {
    String id();                                        // "design", "race-advice"
    String systemPrompt();
    void checkAccess(String organization, String target);   // throws TopicAccessDeniedException, before any model call
    TopicTools tools(TopicContext context);              // per turn; TopicTools = callbacks object + toolCalls counter
}
record TopicContext(String organization, String subject, String principal, String target) {}
```

- `DesignAssistant` became `TopicAssistant` (the runner, over every `AssistantTopic` bean) and `DesignTopic` (the
  former prompt and `DraftTools`). `Caller.mayDesign()` is now read by `DesignTopic` only; `AssistantAccess` is
  unchanged.
- The plan's `subject` is called **`target`** in code: `subject` already names the calling user.
- Endpoint `POST /organizations/{orgKey}/assistant/turns`: `TurnRequest(message, sessionId, topic?, target?)`.
  `topic` defaults to `design`. Unknown topic → 404; topic refuses the caller → 403; topic ≤ 63 and target ≤ 200
  characters, else 400. The endpoint itself only checks that the organization is the caller's.
- Sessions store `topic` and `target` (nullable columns; a null topic is a design session). A turn must name the
  same topic and target as the session, otherwise the session is "not found" (404): a conversation never changes
  subject. `AssistantSessions.history` takes topic and target; `open` has a 4-argument form.
- The topic is checked on **every** turn, not only when the session opens, so a lost role or registration takes effect
  immediately.
- `AssistantAuditLog.Turn` gained a trailing `topic` component; a custom audit bean in another repo that
  constructs `Turn` must pass it. Reading it needs no change.
- A topic without tools returns `TopicTools.none()` (null callbacks): Spring AI rejects an object with no `@Tool`
  methods, so the runner skips `.tools(...)` then.
- Contract: `assistant-api.yaml` documents `topic` and `target`. The frontend is untouched (phase 4); old clients
  keep working because both fields are optional.
- Tests: `TopicAssistantTest` (prompt per topic, access before any model call, unknown topic, audit topic, session
  open), `DesignTopicTest`, `AssistantSessionsTest` (topic/target isolation), `AssistantEndpointTest`.

## 4. Analysis topic: pluggable pre-processing — built 2026-12-19, phase 2a

Decision D7 (2026-12-19, user): **the pre-processing is pluggable too.** A CRM starter needs nothing that a race needs:
no tracks to clean, resample and segment, but records to deduplicate, join and bucket. So the platform does not
prescribe a pipeline; it prescribes where the pipeline ends.

```mermaid
flowchart LR
  subgraph provider["AnalysisProvider (one per domain; starter / business repo)"]
    S[sources: base-entity, files, APIs] --> P[pre-processing: its own stages]
    P --> D[detectors / rules]
    D --> R[rank by impact]
  end
  R --> A["Analysis: summary, findings, limitations"]
  A --> T[AnalysisTopic: 3 read-only tools]
  T --> M[model]
```

- **Core, `core.analysis`:** `AnalysisProvider` (`id`, `guide`, `checkAccess`, `analyze(AnalysisRequest)`) and the
  domain-neutral result: `Analysis(summary, findings, limitations)` and `Finding(id, category, severity, title, cause,
  impact{value, unit}, from, to, subjectIds, detail)`. The provider's `analyze` is the plug point: everything before it
  is the provider's own business, and a provider may make its stages pluggable in turn (a track format, a detector).
- **base-ai, `ai.analysis`:** `AnalysisTopic` turns any provider into an assistant topic named by `provider.id()`;
  `AiConfiguration` registers one for every `AnalysisProvider` bean. The generic instructions are fixed (use only tool
  results, cite `[finding:ID]`, say what the data cannot tell); the provider's `guide()` is appended.
- **Tools** (`AnalysisTools`, read-only, built per turn): `get_summary`, `list_findings(category?, limit?)` (default
  10, at most 20, provider's order), `get_finding(id)`. The analysis runs on the first call and is kept for the turn.
  Calls are capped by `maxToolCalls` and audited as `<providerId>.<tool>` with an argument hash.
- **Who is analysed is never an argument:** the provider gets the `AnalysisRequest` the turn started with.
  Provider text taken from user data is flattened to one line and clipped to 300 characters before the model reads it.
- **Replaces** the plan's `compare_with` tool: comparing with a rival is a provider concern (privacy decision §8.3)
  and, when wanted, appears as findings. It can be added as an optional provider capability without touching this.
- **Impact is a plain number with a unit** (`s`, `m`, `EUR`), so findings from any domain rank and read the same way.
- Not done: caching an analysis across turns (a provider may cache itself); localized finding text (providers write
  in one language today, and the model answers in the user's).
- Tests: `AnalysisTest` (core model), `AnalysisToolsTest`, `AnalysisTopicTest` (a race and a CRM provider side by side
  through one `TopicAssistant`, each with its own guide).

### 4.1 The race provider — built 2026-12-19, phase 2b

`RaceAdviceProvider` (id `race-advice`) is in `processpuzzle-biz`, `libs/sailrc-analysis/backend`
(`sailrc-analysis-backend`, branch `feature/sailrc/race-analysis`). It depends on `processpuzzle-core` only.

- **Data (starter, common 0.1.34):** `sailrc-boat-track` (race, registration, `format`, `recordedFrom/To`, `pointCount`,
  `sampleIntervalSeconds`, and the track as an **ARTIFACT file**) and `sailrc-race-wind-reading` (race, time, direction
  it blows from, speed). The track is a file because the platform has no array value kind and a 3 h race at 1 Hz is
  ~11 000 points per boat; this replaces the "columnar `points` attribute" default of §8.6. Both are shared like the
  registration (written by the entering club, readable by every SailRC organization). The race's `state` is
  `FINISHED` when closed (§8.4).
- **Ports** (the composition root implements them over base-entity, phase 3): `RaceDirectory` (race with laps, marks,
  entrants, wind; the asker's own registrations in a race) and `TrackSource` (the track files).
- **Pipeline, each stage an interface:** `TrackParser` (columnar JSON, CSV, GPX; selected by the entity's `format`) →
  `TrackCleaner` (drops invalid, duplicate and impossible points; counts gaps; measures the sampling interval) →
  `MarkClassifier` (reads a mark's role from its kind's name; the order of the rounding marks is the order the organiser
  entered them) → `LapSegmenter` (last start-line crossing before the first mark, nearest approach to each mark within
  60 m, finish-line crossing) → `ManeuverFinder` (heading change of 60° within 8 s on a 1 Hz grid; cost = progress toward
  the next mark given up, in seconds at the boat's own pace) → `Detector`s → ranking by seconds lost.
- **Detectors built:** `StartDetector` (over the line before the gun; later than the median boat, with distance behind the
  line and speed at the gun as the cause), `LegSplitDetector` (leg slower than the fleet's median by ≥ 3 s and ≥ 3 %),
  `ManeuverDetector` (tack or gybe costing ≥ 3 s more than the fleet's median). Not yet: marks rounded wide or slow,
  layline and favoured-side findings (they need the wind series, which is modelled and carried but not used).
- **Fleet figures** (medians, bests, ranks) are offered only when ≥ 3 boats contribute; otherwise the comparison is left
  out and the analysis says so. The result names no other boat. Place is by finish time after the gun.
- **Target and access:** the target is the race id; `raceId#registrationId` names a boat. A person who sails in the race
  analyses their own boat only (one boat: implicit; several: they must name one); an official may analyse any. Checked in
  `checkAccess`, before any model call, and again in `analyze`. The race must be closed.
- **Limits it reports itself:** laps it could not read (no start line, no marks), a track with gaps, discarded points or
  a coarse sampling interval, unreadable files, boats without a track, too small a fleet, and always "wind is not used".
- Tested on a simulated windward-leeward race (`SyntheticRace`, 1 Hz, deterministic): a boat that starts 28 s late and
  tacks slowly gets exactly the start, leg-1 and tack findings, in rank order, and a boat sailed like the fleet gets
  nothing above 8 s.
- **Wired (phase 3, built 2026-12-19):** `EntityRaceDirectory` and `ArtifactTrackSource` in
  `processpuzzle-custom-backend` (`com.processpuzzle.custom.sailrc`), and the `AnalysisProvider` bean. **Needs before it
  runs in an application:** a core and base-ai release containing `core.analysis` and the `roles` on `AnalysisRequest`
  (the biz library compiles against `processpuzzle-core` 1.24.2 *with* that package, which the published 1.24.2 lacks).
  The payload shapes of embedded laps and marks are read defensively and are unverified against a real database.

### 4.2 Race findings

| Finding | Measure |
| --- | --- |
| Leg split | Time and rank per leg, gap to the reference |
| Start | Seconds early or late, distance from the line at the gun, speed at the gun |
| Tack / gybe | Count, time lost per maneuver (VMG drop around it), compared with the fleet's average |
| Layline | Overstand or understand at each mark, in metres and seconds |
| Rounding | Speed through the rounding, gap change |
| Wind side | Whether the favoured side was taken, against the wind series |

Layline, rounding and wind side are **not built yet**. Each built finding has an id, a leg, a time range, `secondsLost` as the impact and a short cause. The model's debrief puts the
largest losses first, gives the cause of each and one suggestion for next time, and ends with "what the data cannot
tell"; the eval set (phase 5) checks that it names the seeded top loss.

## 5. Link with the replay

- The analyzer's findings are mapped to replay `events` (`kind`, `t`, `endT`, `actorIds`, `severity`), which the race
  screen feeds to the `track-replay` widget.
- The model cites findings as `[finding:<id>]`. The panel renders each as a button; a click fires `seekTo` with the
  finding's time (and `highlight` for the boat), through the widget's existing inputs.

## 6. Frontend

- `assistant-panel` gains `topic` and `subject` inputs and passes them to `AssistantService.turn`.
- A `quickPrompts` input renders chips ("Where did I lose most time?", "What went wrong at the start?",
  "What should I change next time?").
- Citation rendering: a small parser for `[finding:<id>]` in the streamed reply; unknown ids stay plain text.
- Visibility: the existing probe (401/403/404/428 stays silent), so a stack without a subscription shows nothing.
- Placement: a widget on the closed race screen, beside the replay. The widget names no sailing words; the topic id
  and subject come from its props.
- i18n in the five languages, as every other text.

## 7. Phases

| Phase | Content | Done when |
| --- | --- | --- |
| 1 | Topic port; `DesignAssistant` → runner + `DesignTopic`; endpoint and session fields; audit field | **Built** (PR #1921) |
| 2a | `AnalysisProvider` SPI and result model in core; generic `AnalysisTopic` and tools in base-ai | **Built**: two unrelated providers run through one assistant; no domain code in the framework |
| 2b | Race provider in the business repo: pipeline stages, detectors, ranking, on synthetic races (no model) | **Built** (start, leg split, maneuvers; layline and wind side pending the wind series) |
| 3 | Wire the race provider: the `RaceDirectory` and `TrackSource` adapters over base-entity and the artifact store, bean in `processpuzzle-custom-backend`; stubbed-model integration test | A non-participant is refused before any model call; another boat's data is unreachable |
| 4 | Frontend: topic input, chips, `[finding:ID]` citations, replay seek | Component specs; checked in a browser against json-server |
| 5 | Eval set: a handful of synthetic races with known mistakes, real model | The advice names the seeded top loss in each case; thresholds recorded here |

## 8. Open decisions

1. **Analyzer location.** Business repo only, or a generic "compare a track against a fleet" analyzer in core?
   Default: business repo.
2. **Who may ask — decided 2026-12-19:** participants about their own boat only; officials about any boat. Participant
   link: the sailor's `account` attribute (the sign-in subject) on `sailrc-club-sailor`, matched to the registration's
   skipper. Official: the realm role `race-official` on the asker's token, carried into `AnalysisRequest.roles` at turn
   start, since tools run off the request thread. Both are checked before any model call.
3. **Fleet privacy.** May the advice name rivals and show their tracks, or only anonymized ("the leader gained 12 s
   here")? Default: anonymized unless the race publishes its tracks (the replay already shows them).
4. **Trigger.** "Closed" = race `state = FINISHED` (the race lifecycle's states are DRAFT, ANNOUNCED, STARTED, FINISHED,
   CANCELED). Advice on demand only, or also generated once at close? Default: FINISHED, on demand.
5. **Persistence.** Chat only, or also saved on the race as a document the sailor keeps? Default: chat only; saving
   is a later step (a report template, see [report templates](../document-vs-report-template.md)).
6. **Track storage shape — decided 2026-12-19:** a `sailrc-boat-track` entity per boat and race whose track is an
   ARTIFACT file (columnar JSON, CSV or GPX). Reason: there is no array value kind, and the points do not belong in a
   payload column. The replay widget will need a loader that reads the file (it reads an attribute today); a separate track
   store stays possible behind `TrackSource`.

## 9. Risks

- **Hallucinated causes.** Mitigated by findings carrying a machine-readable cause and the prompt requiring citations;
  measured by the eval set.
- **Data quality.** Coarse or gappy tracks give weak findings; the analyzer reports this itself.
- **Cost.** One debrief is several tool turns; the existing quota and `maxToolCalls` bound it. Consider caching the
  analyzer result per race and boat.
- **Wind data.** Several findings need a wind series; without one the wind-side and layline findings are omitted, not
  guessed.
