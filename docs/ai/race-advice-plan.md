# Race advice – post-race AI debrief (plan)

2026-12-19 · status: phases 1 and 2a built, 2b blocked on §8.6, 3–5 not started · open decisions in §8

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

### 4.1 The race provider (business repo, phase 2b)

An `AnalysisProvider` with id `race-advice`, in `processpuzzle-biz` (a new `libs/sailrc-analysis/backend` library,
beside `platform-admin`), registered as a bean by `processpuzzle-biz-backend`.

- **Access (`checkAccess`):** race is closed (§8.4), and the caller is a registered participant or a race official.
- **Its own pipeline,** each stage an interface so a deployment can swap one: `TrackSource` (reads `BoatTrack`
  objects of the race through base-entity, or another format), `TrackCleaner` (drops spikes and duplicates, fills small
  gaps, flags large ones), `LegSegmenter` (splits a track at the course marks), `Detector`s (below), and the ranking
  by `secondsLost` against a reference (leader, median or a chosen rival).
- **Detectors:** leg split, start, tack/gybe, layline, rounding, wind side (the table in §4.2).
- **Limitations it reports itself:** gaps in the track, a coarse sampling interval, no wind series (the wind-side
  and layline detectors are then omitted, not guessed).
- Tested on synthetic races with known mistakes, no model involved.
- **Blocked on a decision:** the starter has no `BoatTrack` or `WindReading` entity yet (race.yaml models the race,
  laps and marks only). The track record's storage shape has to be agreed first (§8.6).

### 4.2 Race findings

| Finding | Measure |
| --- | --- |
| Leg split | Time and rank per leg, gap to the reference |
| Start | Seconds early or late, distance from the line at the gun, speed at the gun |
| Tack / gybe | Count, time lost per maneuver (VMG drop around it), compared with the fleet's average |
| Layline | Overstand or understand at each mark, in metres and seconds |
| Rounding | Speed through the rounding, gap change |
| Wind side | Whether the favoured side was taken, against the wind series |

Each has an id, a leg, a time range, `secondsLost` as the impact and a short cause. The model's debrief puts the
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
| 2b | Race provider in the business repo: pipeline stages, detectors, ranking, on synthetic races (no model) | Each seeded mistake produces the expected finding and rank. Blocked on §8.6 |
| 3 | Wire the race provider: bean in `processpuzzle-biz-backend`, access rule, guide text; stubbed-model integration test | A non-participant is refused before any model call; another boat's data is unreachable |
| 4 | Frontend: topic input, chips, `[finding:ID]` citations, replay seek | Component specs; checked in a browser against json-server |
| 5 | Eval set: a handful of synthetic races with known mistakes, real model | The advice names the seeded top loss in each case; thresholds recorded here |

## 8. Open decisions

1. **Analyzer location.** Business repo only, or a generic "compare a track against a fleet" analyzer in core?
   Default: business repo.
2. **Who may ask.** Participants about their own boat only, or coaches and officials about any boat? Default:
   participants about their own boat; officials about any.
3. **Fleet privacy.** May the advice name rivals and show their tracks, or only anonymized ("the leader gained 12 s
   here")? Default: anonymized unless the race publishes its tracks (the replay already shows them).
4. **Trigger.** "Closed" = race `state = completed`? Advice on demand only, or also generated once at close?
   Default: completed, on demand.
5. **Persistence.** Chat only, or also saved on the race as a document the sailor keeps? Default: chat only; saving
   is a later step (a report template, see [report templates](../document-vs-report-template.md)).
6. **Track storage shape (blocks 2b).** Where do track records live? Options: a `BoatTrack` entity per boat and race
   with a columnar `points` attribute (what the replay widget already reads, ~20 MB per race), or a separate track
   store behind `TrackSource`. Default: the entity, since the replay uses it and the `TrackSource` stage hides the choice.

## 9. Risks

- **Hallucinated causes.** Mitigated by findings carrying a machine-readable cause and the prompt requiring citations;
  measured by the eval set.
- **Data quality.** Coarse or gappy tracks give weak findings; the analyzer reports this itself.
- **Cost.** One debrief is several tool turns; the existing quota and `maxToolCalls` bound it. Consider caching the
  analyzer result per race and boat.
- **Wind data.** Several findings need a wind series; without one the wind-side and layline findings are omitted, not
  guessed.
