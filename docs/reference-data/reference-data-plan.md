# Reference data (global lookup master data) — plan

Status: plan, 2026-12-04. Examples to start with: **countries**, **mime types**. More will follow, some with history.

## 1. Decision: no new feature, reuse BaseEntity + commons

Lookups are not hard-coded (the way the standard unit catalog and the ADDRESS country list are). Each lookup is an
ordinary **entity definition**, so the user can change its shape, and its rows are ordinary **records**. Where they live is
already solved by the [commons](../shared-data-commons-concept/shared-data-commons-concept.md): a *shared type* is defined
and stored once in a common organization, every member reads it, only the common's maintainers write it, and nothing is
hard deleted (records are retired).

What is missing is a common that **every** organization is a member of, and the notion of a value that is valid for a period.

### How measurement does it today (for comparison)

| Part | Mechanism | Takeaway |
| --- | --- | --- |
| Standard units | one static JSON (`standard-units.json`), shared by Java and TS | fixed, needs a release to change — what we want to avoid |
| Organization units | DB, per org, frozen after create, **retired never deleted** | same retire rule as commons |
| Exchange rates | DB, per org, `validFrom`; a rate holds until the pair's next one | the history idea, but hand-coded for one type |

## 2. Design

### 2.1 The platform common
- One reserved organization, key `platform-common` (property `processpuzzle.reference-data.common-key`, blank = off).
- `DataSpaceDirectory.commonsOf(org)` includes it for every organization except itself; `isCommon` is true for it.
  Implemented in `DataSpaceDirectoryAdapter` (base-starter-backend), no starter row needed.
  `membersOf` keeps answering only starter members (it drives release fan-out; the platform common is rolled out by
  seeding, not by release).
- Created and seeded at startup by a loader (organization row + Keycloak organization like starter commons, §12.3 of the
  commons concept), definitions + records from seed YAML, create-only like the other seeds.
- Reserved codes: a member may not define a type whose code a platform type has (existing rule, now global).

### 2.2 Validity (`validFrom` / `validTo`)
The "change it, keep the old value with an expiry" case. Two ordinary DATE attributes plus a definition flag:
- `validity: { from: validFrom, to: validTo }` on the entity definition (both optional dates, `to` inclusive).
- Natural key of such a type is `[code, validFrom]`; the validator rejects **overlapping** periods for the same code.
- Reads: list/search/pickers take `asOf` (default today) and return the records valid then; fetching by id (and thus
  resolving a stored reference) ignores validity, so old data still shows its old value.
- Changing a value = set `validTo` on the old record, add a new record from the day after. Retire stays for mistakes.

### 2.3 Upload / download
Already in the backend: `/organizations/{orgKey}/records/export` and `/import` (add/upsert, dry run). Missing: UI.
The common's generated staff application (§12.2) gets **Import / Export** actions per shared type (CSV and the YAML records format).

### 2.4 Administration
`platform-admin` lives in the private biz repo, so this repo ships only reusable parts: the platform common, its generated
application and the import/export component. Biz adds a link to the common's application (like the Commons overview, §12.4).

### 2.5 Consumers
Countries and mime types become types `country` and `mime-type` of the platform common. Members refer to them with the
existing REFERENCE/LOOKUP control. The ADDRESS control keeps its static list as fallback until a country type is available.

## 3. Phases (one PR each)
1. **Platform common** — directory adapter, config, bootstrap loader, seed YAML for `country` (ISO 3166: code, alpha3, name,
   validFrom/validTo as plain dates) and `mime-type`; integration test: a plain tenant reads both, cannot write.
2. **Validity** — contract + `BaseEntityDefinition.validity`, validator (overlap, key), `asOf` on search, pickers pass it.
3. **Import / export UI** — component in base-entity-frontend, wired into the common's generated application; CSV support.
4. **Consumers** — ADDRESS country from the platform type, `AppAsset` mime type validated against it; docs, testbed demo.

## 4. Decisions (2026-12-04)
- **First maintainer:** platform-admin. The platform common's first `org-admin` login is provisioned by platform-admin
  (biz repo), which also answers §12.5 of the commons concept for this common.
- **Translated names:** translated in the UI. Country names come from `Intl.DisplayNames` keyed by the ISO code, so the
  `country` type stores codes and dates only; no per-locale attributes. Mime-type names are not translated.
