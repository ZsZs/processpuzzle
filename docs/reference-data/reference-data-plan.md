# Reference data (global lookup master data) — plan and status

Status: all four phases are built and merged to `develop` (PR #1667 and PR #1668, December 2026). Examples: **countries**,
**mime types**. Open items are listed in §5.

## 1. Decision: no new feature, reuse BaseEntity + commons

Lookups are not hard-coded (the way the standard unit catalog and the ADDRESS country list were). Each lookup is an
ordinary **entity definition**, so the user can change its shape, and its rows are ordinary **records**. Where they live is
already solved by the [commons](../shared-data-commons-concept/shared-data-commons-concept.md): a *shared type* is defined
and stored once in a common organization, every member reads it, only the common's maintainers write it, and nothing is
hard deleted (records are retired).

What was missing was a common that **every** organization is a member of, and the notion of a value that is valid for a
period. Both are built.

### How measurement does it today (for comparison)

| Part | Mechanism | Takeaway |
| --- | --- | --- |
| Standard units | one static JSON (`standard-units.json`), shared by Java and TS | fixed, needs a release to change — what we want to avoid |
| Organization units | DB, per org, frozen after create, **retired never deleted** | same retire rule as commons |
| Exchange rates | DB, per org, `validFrom`; a rate holds until the pair's next one | the history idea, now generalised to any type with validity (§2.2) |

## 2. Design, as built

### 2.1 The platform common (phase 1)
- One reserved organization, key `platform-common` (`PlatformCommon.KEY` in processpuzzle-core).
- `DataSpaceDirectoryAdapter` (base-starter-backend) includes it in `commonsOf(org)` for every organization except itself,
  and `isCommon` is true for it. No starter row is needed. `membersOf` still answers only starter members.
- `ReferenceDataLoader` (base-entity-backend) seeds `reference-data/*.yaml` at startup: definitions with their released
  copies, and records only for a type that has none. Create-only, like the other seeds. It is not gated by a property.
- Seeds: `country` (249 ISO 3166-1 alpha-2 codes, the same list the ADDRESS control had) and `mime-type` (45 entries, with
  extension and name).
- **Not built:** the platform common's Keycloak organization and its first login. That is platform-admin's, in the biz repo
  (§4).

### 2.2 Validity (phase 2)
- A type declares `validity: {from, to}` over two DATE attributes (`to` optional, inclusive). `from` must be part of one
  of the type's identifiers, so each period of a series is its own record. The series is the identifier that holds `from`,
  without `from`.
- A write whose period overlaps a live record of the same series is refused (409). Adjacent periods are allowed, and so are
  overlaps between different series. Checked on create, update and reinstate (`EntityObjectScope.requireNoOverlap`).
- The list takes `asOf` (ISO date). For a type with validity it defaults to today and lists the records whose period
  holds the day; a type without validity ignores it. Fetching by id is unchanged, so an old reference still resolves to
  the value it stored.
- The `asOf` filter reads periods in the application and filters by id, not with JSON SQL functions, so it behaves the
  same on PostgreSQL and H2. The cost is that a validity type's records are loaded for each list. That is fine for
  reference data; a large validity type would need a database-side query.
- Changing a value = end the old record (`to`), add a new record from the day after. Retire stays for mistakes.

### 2.3 Upload / download (phase 3)
- The backend exports and imports YAML only (`/organizations/{orgKey}/records/export` and `/import`, with `add`/`upsert` and
  a dry run). CSV was dropped: it is not needed.
- The entity toolbar has **Export** and **Import** beside the PDF export, for metadata-defined types the user may write.
  Import is a dry run first, shown in a dialog; it is disabled while any record is refused. A kept import reloads the
  list of that type.
- The generic toolbar was chosen over the common's generated staff application, so every type gets the actions. Biz may
  still link to the common's application.

### 2.4 Administration
`platform-admin` lives in the private biz repo, so this repo ships only reusable parts: the platform common, the seeds, and
the import/export toolbar. Biz adds the link to the common's application (like the Commons overview, §12.4).

### 2.5 Consumers (phases 2 and 4)
- **Pickers use the day of the record.** An attribute may name a DATE attribute of its own record (`asOfAttribute`). A
  lookup of a type with validity lists the records valid on that day and reloads when it changes; the foreign-key picker
  passes the same day to its list. The validator refuses a day that is not a DATE attribute, and the setting on an
  attribute that links to no type.
- **ADDRESS countries** are read from the platform `country` records, once per session. If they cannot be read, the
  built-in ISO list is used. Names are still translated in the UI with `Intl.DisplayNames`; no per-locale attribute.
- **App asset uploads** are checked against the platform `mime-type` records. A type not on the list is refused with 415
  and nothing is stored. An empty list refuses nothing. base-app declares the `MimeTypeCatalog` port; the testbed supplies
  it from the platform common.

## 3. Phases (one PR each, as built)
1. **Platform common** — directory adapter, the `country` and `mime-type` seeds, and the create-only loader. Merged in #1667.
2. **Validity** — the definition setting, the validator and overlap rule, `asOf` on lists, and the day for pickers (§2.5).
   Built in #1667 and #1668.
3. **Import / export** — the toolbar actions, YAML only. Built in #1667.
4. **Consumers** — the ADDRESS country list and the mime-type check on app assets. Built in #1668.

## 4. Decisions (2026-12-04)
- **First maintainer:** platform-admin. The platform common's first `org-admin` login is provisioned by platform-admin
  (biz repo), which also answers §12.5 of the commons concept for this common.
- **Translated names:** translated in the UI. Country names come from `Intl.DisplayNames` keyed by the ISO code, so the
  `country` type stores codes and dates only; no per-locale attributes. Mime-type names are not translated.
- **Unknown mime types:** refused, not logged (415).
- **CSV:** not built.

## 5. Open items
- **Biz repo:** the designer fields for `validity` and `asOfAttribute`, and the platform common's Keycloak organization and
  first login.
- **Release member checks:** `membersOf` answers only starter members, so a platform type's removal would not be checked
  against members. Seeds are create-only, so no platform type can be removed yet.
- **Large validity types:** the `asOf` filter loads a validity type's records; a database-side query is needed before a
  large type uses it.
- **Mime and country lists:** the mime list is read on each upload and the countries once per session. Caching is needed
  if either list grows.
