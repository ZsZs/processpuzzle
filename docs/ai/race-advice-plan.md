# Race advice – post-race AI debrief (plan)

2026-12-19 · status: phase 1 built (uncommitted), phases 2–5 not started · open decisions in §8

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

## 4. Race-advice topic (business repo)

### Access (`checkAccess`)

- The race is closed (open point: §8.4).
- The caller is a registered participant (skipper or crew) of the race, or holds a race-official role.
- Unlike design, there is no draft and nothing is written: every tool is read-only.

### Deterministic analyzer

A plain Java service over the base-entity objects (`BoatTrack`, `Course`, `Mark`, `WindReading`), unit-tested on
synthetic races with known mistakes. For one boat against a reference (fleet leader, fleet median, or a chosen rival):

| Finding | Measure |
| --- | --- |
| Leg split | Time and rank per leg, gap to the reference |
| Start | Seconds early or late, distance from the line at the gun, speed at the gun |
| Tack / gybe | Count, time lost per maneuver (VMG drop around it), compared with the fleet's average |
| Layline | Overstand or understand at each mark, in metres and seconds |
| Rounding | Speed through the rounding, gap change |
| Wind side | Whether the favoured side was taken, against the wind series |

Each finding has an id, a leg, a time range, `secondsLost` and a short machine-readable cause. They are ranked by
`secondsLost`. The analyzer states its own limits (a gap in the track, too coarse a sampling interval) as findings
of severity `info`, so the model can say what the data cannot tell.

### Tools (per turn, built with the caller's boat)

| Tool | Returns |
| --- | --- |
| `get_race_summary` | Result, legs, wind and course, fleet size |
| `list_findings(sortBy, limit)` | Ranked findings of the caller's boat |
| `get_finding_detail(id)` | The numbers behind one finding |
| `get_leg_comparison(leg, vsBoat?)` | Leg splits against the leader, median or a chosen rival |
| `compare_with(boat)` | Side-by-side summary; subject to the privacy rule (§8.3) |

Results are compact (a few hundred tokens). The boat is fixed from the session; a tool never accepts "which sailor".

### Prompt

The model writes a short debrief: the largest losses first, the cause of each, one suggestion for next time, and a
final "what the data cannot tell". It must cite finding ids and use only numbers a tool returned. It asks a question
when the request is ambiguous (which leg, which rival). The prompt is covered by the eval set (§6).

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
| 1 | Topic port; `DesignAssistant` → runner + `DesignTopic`; endpoint and session fields; audit field | Existing design tests unchanged and green; a test topic is reachable through the endpoint |
| 2 | Analyzer + findings on synthetic races (no model) | Each seeded mistake produces the expected finding and rank |
| 3 | Race topic: access, tools, prompt; stubbed-model integration test | A non-participant is refused before any model call; tools cannot read another boat |
| 4 | Frontend: topic input, chips, citations, replay seek | Component specs; checked in a browser against json-server |
| 5 | Eval set: a handful of synthetic races with known mistakes, real model | The advice names the seeded top loss in each case; thresholds recorded in the doc |

Phase 1 is the only one that touches core; it is shippable alone. Phases 2–3 are in the business repo.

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

## 9. Risks

- **Hallucinated causes.** Mitigated by findings carrying a machine-readable cause and the prompt requiring citations;
  measured by the eval set.
- **Data quality.** Coarse or gappy tracks give weak findings; the analyzer reports this itself.
- **Cost.** One debrief is several tool turns; the existing quota and `maxToolCalls` bound it. Consider caching the
  analyzer result per race and boat.
- **Wind data.** Several findings need a wind series; without one the wind-side and layline findings are omitted, not
  guessed.
