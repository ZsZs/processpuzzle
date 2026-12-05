# Synthetic Race Generator — Concept

A generator for synthetic sailing fleet races with known ground truth, used to test the analysis layer, the wind estimate, the race replay and the race advisor.

Status: draft, 2026-11-23

Related: `race-advisor-concept.md`, `race-replay-concept.md`

---

## 1. Goal

Public sample traces are scarce: there is no open dataset of full fleet races with course and wind that can be used freely. Real traces also come without an answer key, so nobody knows which tacks, wind shifts and rule situations really happened.

The generator takes a scenario and a seed and produces a complete race (tracks, wind readings, course) together with a **truth file** listing everything that really happened. Detectors, the wind estimate and the advisor are then scored against that truth.

Synthetic data is a complement, not a replacement. Real traces (the SailRC clubs' own data, public sources) are still needed to calibrate noise levels and to check realism.

## 2. Uses

- **Detector tests:** precision, recall and timing error for tack, gybe, start, mark rounding and rule-situation detection.
- **Wind estimate tests:** compare the fleet-derived and device-assisted wind estimate against the true wind.
- **Quality tiers:** sweep sampling rate and noise to measure at which point each detector breaks down. The results replace guesses in the `min_sampling_hz` tiers of the advisor definition.
- **Advisor golden set:** scripted tactical stories with expected findings, to check that the debrief mentions the planted story, cites the right rule and invents nothing else.
- **Replay development and e2e tests:** a reproducible fleet for the replay widget without waiting for real data.

## 3. Architecture

```mermaid
flowchart TD
    S[Scenario YAML + seed]
    W[Wind model]
    B[Boat model and behavior policy]
    I[Scripted incidents]
    SIM[Simulation - internal step 0.1 s]
    REC[Recording model - rate, noise, dropouts]
    OUT[Inputs - GPX/CSV tracks, wind readings, course]
    TRUTH[Truth file - events, true wind, finishing order]
    EVAL[Evaluation harness]
    DET[Analysis layer under test]
    ADV[Advisor under test]

    S --> W
    S --> B
    S --> I
    W --> SIM
    B --> SIM
    I --> SIM
    SIM --> REC
    SIM --> TRUTH
    REC --> OUT
    OUT --> DET
    DET --> EVAL
    TRUTH --> EVAL
    DET --> ADV
    ADV --> EVAL
```

## 4. Scenario definition

A seeded YAML file, so every run is reproducible.

- **Course:** windward-leeward with a configurable number of laps, mark positions and start line.
- **Wind model:** mean direction and speed; oscillations (period, amplitude); persistent shifts at set times; puffs or a left/right pressure gradient across the course.
- **Fleet:** number of boats, a speed factor per boat for skill, a simple polar.
- **Recording:** sampling rate, GPS noise, dropouts, positions of the wind devices.

Sketch:

```yaml
scenario:
  key: windward-leeward-basic
  seed: 42
  course:
    type: windward-leeward
    laps: 2
    leg_length_m: 1200
    start_line_m: 150
  wind:
    mean_direction_deg: 220
    mean_speed_kn: 12
    oscillation: { period_s: 600, amplitude_deg: 8 }
    shifts:
      - { at_s: 1500, delta_deg: 12, persistent: true }
    gradient: { side: left, pressure_gain_pct: 10 }
  fleet:
    boats: 20
    speed_factor: { distribution: normal, mean: 1.0, sd: 0.03 }
  recording:
    sampling_hz: 1
    position_noise_m: 3
    dropout_probability: 0.002
    wind_devices:
      - { name: windward, at: windward-mark }
      - { name: leeward, at: leeward-gate }
```

## 5. Boat model

- **Sailing angles:** upwind about ±42° to the wind, downwind about ±140°. Speed comes from the polar, scaled by the boat's skill factor.
- **Maneuvers:** every tack or gybe costs speed and takes a recovery time, so "time lost per maneuver" has a real answer to check.
- **Behavior policy:** tack on headers beyond a threshold, prefer the lifted tack, approach the layline with a boat-specific error, round marks with a turning radius.
- **Starts:** random timing error per boat; a few boats are over the line early.
- **Scripted incidents:** deliberately created rule situations, such as a port/starboard crossing where the give-way boat fails to keep clear, or an overlap at a mark. Random simulation rarely produces clean rule situations, so these are forced.

## 6. Recording model

This part exercises the preprocessing and the confidence logic.

- Internal step of 0.1 s, output at the configured rate.
- Position noise with slowly drifting error (not only white noise), occasional outliers, and gaps where the signal drops out.
- Wind device readings at 2-3 points with their own noise and offset.

## 7. Outputs

**Inputs for the platform:** GPX or CSV per boat, wind readings and course, ideally in the platform's import format.

**Truth file:**
- tack and gybe times per boat
- mark roundings and start line crossings
- rule situations, including which boat had right of way
- wind shift times, true wind series and field
- true finishing order

## 8. Evaluation harness

- **Matching:** run the detectors and compare against the truth within time tolerances.
- **Metrics:** precision and recall per event type, timing error, wind estimate error, rule-situation hits.
- **Sweeps:** vary sampling rate and noise to produce quality curves per detector. These curves give the measured values for the quality tiers (full, reduced, basic).

## 9. Golden set for the advisor

Scripted tactical stories with expected findings, for example:

- the left side paid because of a persistent shift
- a late tack overstood the layline
- boat B fouled boat A at the windward mark

The advisor's debrief is checked for two things:

1. It mentions the planted story and cites the correct rule.
2. It does not invent other events. Hallucination checks are often the hardest part of AI testing, and the truth file makes them possible.

## 10. Implementation notes

- A separate library in the Nx monorepo.
- Suggested language: TypeScript, so the same generator can feed the replay development in the browser and the e2e tests without a separate Python toolchain.
- Deterministic by seed: the same scenario always produces the same race and the same truth file.

## 11. Limits

- Synthetic data is never as messy as real races. Real traces from the clubs or public sources should calibrate the noise levels.
- Do not tune detectors only on simulated data, otherwise they learn the simulator instead of real sailing.
- The behavior policy is a simplification of human tactics; it produces plausible but not representative fleet behavior.

## 12. Open decisions

1. **Language and location:** TypeScript in the Nx monorepo, as suggested, or another toolchain.
2. **Import format:** which platform import format the generator should write directly.
3. **Polar:** a generic parametric polar first, or a real class polar (which class does SailRC target first?).
4. **Scale:** typical fleet sizes and race durations to test, including stress cases for the replay payload.

## 13. Suggested build order

1. Wind model plus a single boat with polar and tacks.
2. Fleet, course and start.
3. Recording noise and truth file.
4. Evaluation harness for tack detection and wind estimate.
5. Scripted rule incidents and the golden stories.
