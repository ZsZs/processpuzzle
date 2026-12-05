# Race Advisor — Concept

AI-supported tactical advice for sailors in the SailRC business starter, based on traced race paths.

Status: draft, 2026-11-21

---

## 1. Goal

Give sailors a post-race debrief that is based on their traced path and the fleet's tracks. The debrief points out tactical gains and losses, explains rule situations with rule citations, and links findings to well-known tactics.

The advisor is a specialized AI that is owned by the platform and is separate from the builder chat that helps create custom applications.

## 2. Principles

1. **No training or fine-tuning.** Knowledge changes (the racing rules update every four years), answers need citations, and there is little training data. Retrieval plus a general LLM is the better fit. Fine-tuning can be revisited later, only for tone.
2. **Code computes, the AI explains.** LLMs are poor at reading raw GPS tracks. All verifiable facts are computed by deterministic functions. The LLM only receives typed findings and interprets them.
3. **Confidence is explicit.** Every finding carries a confidence level derived from the data quality (sampling rate, wind data). The advisor may only be precise about high-confidence findings and must say so when data is too coarse.
4. **Knowledge is platform data.** Rules and tactic cards are stored as platform entities, so coaches and clubs can maintain them without touching the agent.
5. **Start asynchronous.** Begin with a post-race debrief. Live advice can follow later.

## 3. Data situation

- **Tracks:** most boats are traced (fleet tracks).
- **Sampling rate:** not decided yet, will be configurable. The analysis must be rate-aware.
- **Wind:** difficult to obtain; 2-3 wind devices can be placed on the course. Without devices, the wind is estimated from the fleet's tack angles. Devices calibrate and validate that estimate.
- **Course:** marks and start line come from the race setup.

Recommended device placement: one at the windward mark, one at the leeward gate or start line, optionally one at the side of the course. With three devices, a coarse wind field can be interpolated.

## 4. Architecture

```mermaid
flowchart TD
    subgraph Inputs
        T[Fleet tracks]
        W[Wind devices]
        C[Course setup]
    end
    subgraph Analysis[Analysis layer - deterministic code]
        P[Preprocessing]
        WE[Wind estimate]
        CM[Course model]
        M[Maneuvers]
        S[Start analysis]
        L[Legs and marks]
        PF[Performance]
        R[Rule situations]
        FC[Fleet comparison]
        F[Findings with confidence]
    end
    subgraph Knowledge
        RR[Racing rules]
        TC[Tactic cards]
    end
    A[Advisor agent - LLM via gateway, tools via MCP]
    D[Debrief]

    T --> P
    W --> WE
    C --> CM
    P --> WE
    P --> M
    WE --> M
    CM --> L
    P --> S
    CM --> S
    M --> PF
    L --> PF
    S --> PF
    L --> FC
    M --> R
    PF --> F
    R --> F
    FC --> F
    F --> A
    RR --> A
    TC --> A
    A --> D
```

### 4.1 Analysis layer

| Stage | Purpose |
|---|---|
| Preprocessing | Clean, smooth and resample tracks; attach per-point confidence. Raw points stay untouched in storage. |
| Wind estimate | Derive wind direction from fleet tack angles; calibrate with wind devices. |
| Course model | Marks, legs and start line geometry. |
| Maneuvers | Detect tacks and gybes, compute time lost per maneuver. |
| Start analysis | Line position at the gun, timing, distance from the line. |
| Legs and marks | Leg detection, mark roundings, side-of-course choice. |
| Performance | VMG, speed, trends per leg. |
| Rule situations | Overlaps, port/starboard crossings, close encounters (needs fleet tracks). |
| Fleet comparison | Gains and losses per leg relative to competitors. |
| Findings | Typed events, each with a confidence level. This is the only input the LLM receives about the race. |

Each stage is meant to be a metadata-defined calculation function. This ties into the calculations feature (DMN-based direction), and the foundation stays independent of AI.

### 4.2 Knowledge layer

- **Racing rules:** chunked by rule number, optionally with case book and calls, so every statement can cite "RRS <number>". Rule edition is part of the definition.
- **Tactic cards:** structured entities with *situation, pattern in the findings, recommendation, rationale, source*. They are distilled in our own words from tactics literature. Raw book text is not uploaded, because the books are copyrighted and raw text is poor retrieval material.
- Check the licensing of the rule book text and any case material before shipping them inside the starter.

### 4.3 Reasoning layer

An agent loop using the LLM gateway and the planned MCP server. Tools:

- `get_findings`
- `get_rule`
- `search_tactics`
- `get_wind_summary`

Flow: fetch the key findings, retrieve matching tactic cards and rules, write the debrief with references to timestamps and rule numbers.

## 5. Data quality tiers

The advisor works with any sampling rate, but richer data unlocks richer advice.

| Tier | Typical data | What the advisor can do |
|---|---|---|
| full | about 1 Hz or better, wind devices | Precise maneuver loss, start analysis, rule situations, shift-vs-tactic analysis |
| reduced | about 0.3 Hz | Legs, side choice, approximate maneuvers |
| basic | coarser | Leg-level comparison only; statements stay general |

Below roughly 2-3 seconds per point, rule-situation detection becomes unreliable. Detectors must read the real sampling interval from track metadata and adapt their thresholds.

Advice quality without wind devices: start analysis, maneuver cost, lane choice, mark rounding, rule situations. With wind devices additionally: whether tactical choices matched the shifts (for example tacking on a header, or sailing into the wrong side).

## 6. Advisor definition (draft)

The advisor is a generic platform concept: a definition that ties together analysis functions, knowledge, agent behavior and output. The sailing coach is the first instance. The builder chat can become another advisor profile on the same gateway, and other domains can follow.

```yaml
advisor:
  key: sail-race-coach
  version: 1
  label: { en: Race coach, de: Regatta-Coach }

  trigger:
    on: state-change            # base-state event
    entity: Race
    to: FINISHED
    mode: async                 # debrief is generated in the background

  analysis:                     # deterministic layer
    inputs:
      tracks:  { entity: BoatTrack, scope: race }
      wind:    { entity: WindReading, scope: race, optional: true }
      course:  { entity: Course, scope: race }
    functions:                  # calculation definitions
      - preprocess
      - estimate-wind
      - detect-maneuvers
      - analyse-start
      - analyse-legs
      - detect-rule-situations
      - compare-fleet
    output: { entity: Finding }   # type, time, boat, data, confidence

  knowledge:
    rulebook:
      source: racing-rules      # chunked by rule number
      edition: 2025-2028
      cite: required
    tactics:
      entity: TacticCard        # situation, pattern, advice, rationale
      retrieval: by-finding-type

  agent:
    persona: Experienced race coach, concise, constructive
    languages: [de, en]
    model: { gateway: default, profile: reasoning }
    guardrails:
      - Use only findings and retrieved knowledge as facts
      - Cite the rule number for every rule statement
      - Give precise numbers only for confidence high
      - State plainly when the data is too coarse
    tools:                      # exposed through the MCP server
      - get_findings
      - get_rule
      - search_tactics
      - get_wind_summary

  quality:
    tiers:
      full:    { min_sampling_hz: 1 }
      reduced: { min_sampling_hz: 0.3 }
      basic:   { min_sampling_hz: 0 }

  output:
    entity: Debrief             # text, cited findings, boat, race
    visibility: boat-crew

  evaluation:
    golden-set: sail-race-coach-golden
```

### Design notes

- `Finding`, `TacticCard`, `Debrief`, `WindReading` and the `Race` trigger are ordinary entities and states, so draft/publish and release migrations apply to them as well.
- The starter ships the definition plus starter tactic cards. Clubs can add their own cards or local knowledge without touching the agent.
- The `functions` list only names the calculations; their bodies live in the calculations feature.
- The `tiers` block drives the confidence behavior described in section 5.
- `evaluation` points to a golden set, meaning races annotated by a coach, for regression checks whenever the prompt, model or tactic cards change.

## 7. Open decisions

1. **Guardrails ownership:** free text in each definition, or a platform-owned fixed set (citation required, confidence rules) that definitions can extend but not remove. Recommendation: platform-owned.
2. **Sampling rate defaults:** suggested default 1 Hz during the race, lower otherwise; to be configured per race or club.
3. **Rule and book licensing:** confirm what rule text and case material may be shipped, and which sources may be distilled into tactic cards.
4. **Wind devices:** hardware choice, placement guidance and how readings are ingested as `WindReading`.
5. **Fleet coverage:** behavior when some boats are not traced (rule situations and fleet comparison degrade).

## 8. Suggested build order

1. Track-to-events layer: legs, tacks and gybes, speed, VMG.
2. Fleet-derived wind estimation.
3. Rule-situation detector.
4. Knowledge entities: rules chunked by number, first set of tactic cards.
5. Advisor agent with MCP tools and LLM debrief on top.
6. Wind devices as a later calibration step.
7. Golden set of coach-annotated races and regression evaluation.

Everything deterministic and testable comes before the LLM, so the AI only explains findings that can already be verified.
