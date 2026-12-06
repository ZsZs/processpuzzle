# Platform rules – designer validation as base-rule records

2026-12-06 · status: plan agreed; Phases 1–2 implemented for base-app, Phase 3 screen and Phase 4 for workflow and state built (see §3), not yet merged

The designers (App, Workflow, State machine and the other definition editors) apply checks in the background: while a
form is edited, when it is saved, and before it is published. Today most of them are code. This plan makes the
**single-document** ones explicit as `base-rule` records that the platform ships, that only platform-admin can change,
and that no tenant can see.

## 1. Decisions

| # | Decision | Reason |
| --- | --- | --- |
| D1 | **Scope: the designer's own base-entity forms, one document at a time.** A rule sees the definition being edited and nothing else | Keeps PPCL sandboxed (no host access). Cross-checks (roles, artifacts, event catalog, cycles) stay in code; they may become rules later. |
| D2 | **Reuse the existing machinery.** The form's validation shows the rule violations, and the backend runs the same rules on create, update and publish | `base-app` already does this: `AppRuleValidator` → `RuleEvaluator` port → `EvaluateObject`, nine seeded rules in `processpuzzle-rules.yaml`. |
| D3 | **No new "phase" field.** On save a rule's violation is capped at WARNING; on publish it keeps its real severity | A draft may be incomplete. Only publishing must be blocked. |
| D4 | **Platform rules live in the reserved org `_global`**, evaluated in addition to the tenant's own rules for the same context | The `_global` convention already exists for entity definitions ([business starters design](business-starters/business-starters-design.md)). |
| D5 | **Only platform-admin can create, edit, disable or delete a `_global` rule; everyone may read them** | The rules apply to every tenant's designers, so each designer form loads them like its own organization's. Tenants cannot override or switch them off. (Corrected 2026-12-06: an earlier reading had them hidden from tenants.) |
| D6 | **Seeded from YAML, re-imported on start.** base-rule's importer already upserts | A shipped rule fix reaches every environment on deploy. |
| D7 | **Structural checks stay in code.** Referential integrity, uniqueness and graph checks are not rules | A rule can be disabled; an invariant must not be. |

## 2. How it works

```
form value ──► validator ──► RuleEvaluator port ──► EvaluateObject(orgKey, context, json)
                                                       ├─ rules of orgKey      (tenant's own)
                                                       └─ rules of _global     (platform's)
```

- `context` is the `entityName` of the designer's `BaseEntityDescriptor` (`App Definition`, …), as for the app rules today.
- Each feature keeps its own port, as in `base-app` (`RuleEvaluator`) and `base-workflow` (`RuleEvaluationPort`).
  The composition root binds the adapter; no feature library compiles against base-rule.
- Severity cap (D3) is applied by the feature's validator, which knows whether it is validating a save or a publish.
  base-rule stays unaware of the distinction.
- Evaluation reads the RELEASED channel. Platform rules are shipped, never authored per tenant, so they are released
  on import. Drafts of *tenant* definitions are what get validated, which is why the cap exists.

## 3. Phases

### Phase 1 – `_global` scope in base-rule
- `EvaluateObject`: union of `orgKey` and `_global` rules; on an id clash the `_global` rule wins and the tenant's is ignored.
- Reject creating or importing a tenant rule whose id equals a `_global` rule's.
- Write path for `_global`: separate endpoint, restricted to the platform-admin role (see §4).
- Hide `_global` (see the checklist below).

**Built (branch `feature/platform-rules/global-scope`):** `PlatformRules.ORG_KEY`; `EvaluateObject` adds the `_global`
rules (platform wins an id clash; units and rates are the checked tenant's, through a new `RuleEngine.evaluate` overload);
`CreateRule` and `ImportRules` refuse a tenant rule whose id a platform rule takes; `PlatformRuleAccess` makes every
`RuleEndpoint` and `RuleTranslationEndpoint` call for `_global` require `platform-admin` (an unauthenticated caller is refused).
Seeding needs no code: `sample-rules/_global-rules.yaml` is imported into `_global` by `SampleRuleLoader` and released at once.

**Found, not changed:** base-rule's use cases never consulted the access policy, so for an ordinary organization the rule
endpoints are as open as the deployment's `require-authentication` setting; only `_global` is protected now. The existing
`TenantDataCleaner`, release and assist paths need no change — a tenant's queries are by its own key, and no organization
can be named `_global`.

### Phase 2 – Severity cap
- Add a "mode" (save / publish) to the validators' rule pass; `AppRuleValidator` first.
- Contract unchanged: the cap is applied when mapping a violation to the feature's problem type.

**Built for base-app:** `AppRuleValidator.validateDraft` caps ERROR at WARNING and is what create, update, import and the
validate endpoint use (through `AppDefinitionValidator.validate`); publish and release keep `validate`/`validateStored`
with the rule's own severity. This also changes the *tenant's* rules, which used to block on save: every rule now only
warns on a draft. Workflow and state have no rule pass yet; they take the same split when Phase 4 wires them.

### Phase 3 – Editing UI
- A frontend component in `base-rule-frontend` (core) that lists and edits `_global` rules, reusing the generated rule CRUD.
- The platform-admin application in `processpuzzle-biz` only binds it into its routes and role guard.

**Built (`@processpuzzle/base-rule`):** `PLATFORM_RULE_ROUTES` (path `platform-rule`, the list and form of the rule screen over
the `_global` rules), `PlatformRuleFacade`, `PlatformRuleStore`, and the host's two spreads
`PLATFORM_RULE_FACADE_PROVIDERS` / `PLATFORM_RULE_ENTITY_FACADES`. The host adds the routes behind its staff guard and
`PlatformRuleService` reads `<root>/organizations/_global`. A saved rule is a draft until it is released.
**Built:** `PLATFORM_RELEASE_ROUTES` (path `platform-release`) and `PlatformReleasePanelComponent`, the same release panel
over `<root>/organizations/_global/releases`, through `PlatformReleaseService`. The panel is unchanged; `ReleaseService`'s
root became protected so the subclass can point it at `_global`. Not built: the dry-run dialog. Unverified in a browser.
**Release is staff-only:** `JwtOrganizationAccessPolicy.requireTenant` now sends `_global` to `requirePlatformAdmin`
before any tenant check. Before this, an anonymous caller passed every tenant check when `require-authentication` was off,
so anyone could release `_global`. Covered by `JwtOrganizationAccessPolicyTest` (anonymous, tenant admin, staff).

### Phase 4 – Wire the designers

**Built for workflow and state (backend, release-time only):** a shared port `DefinitionRuleEvaluator` and helper
`DefinitionRuleProblems` in `processpuzzle-core` (one port for all features, not one per feature as base-app has);
`WorkflowReleaseParticipant` and `StateMachineReleaseParticipant` evaluate the rules for the context `Workflow` /
`State Machine Definition` against every draft the release changes, at the rule's own severity (ERROR refuses the
release, WARNING needs confirmation, INFO is dropped). The testbed's `DefinitionRulePortsConfiguration` answers the port
from `EvaluateObject`. Four seed rules, all WARNING, in `sample-rules/_global-rules.yaml`.

**Editing-time warnings (frontend):** `BaseRuleEngineAdapter.loadRulesFor` also loads the `_global` rules for the form's
context, through `PlatformRuleService` (the same resource under `<host>/organizations/_global`), and evaluates them in
the browser like any other rule. They warn rather than block while editing — ERROR is shown as WARNING — and the
platform rule wins an id clash. A failure to read them leaves the form with its own rules. This covers every designer
form at once, since they are all generated from descriptors.
- Extend the port pattern to the other designer features, one at a time, starting with the checks that today only throw
  a message (`ValidationException`, `AppValidationProblem`).
- For each: inventory the checks, classify as *rule* or *code* (D1, D7), seed the rules, delete the code they replace,
  and keep a test that the seeded rule rejects what the code did.

## 4. Protecting `_global` – checklist

Reading is open; every way of *writing* must be closed to tenants.

| Place | Required behaviour |
| --- | --- |
| `createRule` / `updateRule` / `deleteRule` / `importRules` | Only platform-admin may target `_global`; refused for anyone else, unauthenticated included (`PlatformRuleAccess`) |
| `getRule` / `listRules` / `evaluateObject` / `exportRules` / translations | Open: the designer forms read the platform's rules to apply them |
| Create or import of a tenant rule | Refused when a platform rule has the id; evaluation also ignores a tenant rule of a platform id |
| `TenantDataCleaner`, release, backfill | Unaffected: they work by the tenant's own key, and no organization can be named `_global` |

Rule expressions and messages of `_global` are therefore visible to tenant users, in the browser. Write them accordingly.

## 5. Open points

1. **Where the admin screen lives.** [platform-admin](platform-admin-extraction.md) moved to the private repository. The
   plan therefore puts everything reusable in core (`base-rule`) and leaves only binding in `processpuzzle-biz`. If you want
   a screen inside this repository instead, Phase 3 changes.
2. **Which stack — decided 2026-12-06: seed from the repository.** Each stack has its own database. The platform's rules
   reach every stack the way the reference data does (`ReferenceDataLoader` for `platform-common`): the repository is the
   source, and every stack loads it on start. Nothing calls across stacks, and no tenant backend accepts the admin realm.
   - **Source:** `libs/java-shared/base-rule-backend/src/main/resources/platform-rules/platform-rules.yaml`.
   - **Loading:** `PlatformRuleLoader` imports the file into `_global` on every start of every stack, upserts, and
     releases only the rules it wrote. Not gated on a property, unlike `SampleRuleLoader`.
   - **Editing:** platform-admin edits `_global` rules in the admin stack's rule screen and runs the release there. Edits
     last until that stack restarts, so to keep one, **export and commit**: `GET /organizations/_global/rules/export?context=<context>`
     per context the rules use, copy each `rules:` entry into the file, and open a PR. The next deploy reaches every stack.
   - **Not yet verified:** the admin stack's own export (it runs in the private repository), and a stack's first start with
     the file present (the shipped file is tested to import cleanly, not run against a live database).
   - The role is `platform-admin` (`SecurityProperties.platformAdminAuthority`).
3. **Violation location.** `RuleViolation` carries no field path, so problems appear at form level. Acceptable now (D1);
   needed if a canvas designer ever wants to mark a node.
4. **Cost.** GraalJS runs on every save. With few rules this is negligible; revisit if a context grows to dozens.

## 6. Risks

- A `_global` rule with a mistake blocks publishing for **every** tenant. Mitigate with the WARNING cap on save, a
  seed-rule test per rule, and by shipping new rules as WARNING first.
- A tenant that already has a rule with a platform rule's id would be shadowed on rollout (Phase 1 must report these).
- Evaluation failure is reported as ERROR by `EvaluateObject`; for platform rules a broken expression should surface as a
  WARNING to the user and an ERROR in the log.
