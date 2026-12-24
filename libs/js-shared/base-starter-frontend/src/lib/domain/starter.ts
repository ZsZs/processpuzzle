/**
 * The shapes of base-starter-api.yaml. Hand-written like the other base-* libraries' domain types: the
 * contract generates server-side DTOs only.
 */

/** The definition kinds the importer knows, in import order. */
export type DefinitionKind =
  | 'entity'
  | 'state'
  | 'rule'
  | 'calculation'
  | 'chat'
  | 'widget'
  | 'document'
  | 'event'
  | 'artifact'
  | 'role'
  | 'tool'
  | 'task'
  | 'workflow'
  | 'module'
  | 'app'
  | 'translation'
  | 'asset'
  /** Not a definition: a module mounted into, or taken out of, the application. */
  | 'mount';

export type ImportStatus = 'applied' | 'would-apply' | 'rejected';

/**
 * `create` — new; `update` — existed before and the starter brings it again; `delete` — existed before and
 * the starter does not bring it; `keep` — exists already, so the organization's version stays. A replacing starter replaces the
 * organization's definitions rather than merging.
 */
export type ImportAction = 'create' | 'update' | 'delete' | 'keep';

export interface ImportReportItem {
  readonly kind: DefinitionKind;
  /** The definition's key within its kind — an entity code, a state machine's entity name, a rule id. */
  readonly key: string;
  readonly action: ImportAction;
}

export interface ImportError {
  /** Path of the offending file inside the bundle, when the problem is in one. */
  readonly file?: string;
  readonly message: string;
}

export interface ImportReport {
  readonly dryRun: boolean;
  readonly status: ImportStatus;
  readonly starterId?: string;
  readonly version?: string;
  readonly summary?: { readonly created?: number; readonly updated?: number; readonly deleted?: number };
  readonly items?: readonly ImportReportItem[];
  readonly errors?: readonly ImportError[];
  /**
   * What was not done for want of a place — a module installed but not mounted into the application, and why — or that
   * the mounts are drafts of the application, left for its owner to release. Never a refusal.
   */
  readonly warnings?: readonly string[];
}

export interface InstalledStarter {
  readonly starterId: string;
  readonly version: string;
  readonly installedAt: string;
  readonly installedBy?: string;
  /** Definitions of this starter whose current content no longer matches what was imported. */
  readonly customizedDefinitions?: number;
  /** The version the platform offers, when it is newer than the installed one. */
  readonly offeredVersion?: string;
  /** Whether a newer version is on offer; {@link StarterService.upgrade} applies it. */
  readonly upgradeAvailable?: boolean;
  /**
   * Whether it was added to the organization — and so can be removed with {@link StarterService.uninstall} — rather
   * than having replaced what the organization had, which cannot be removed.
   */
  readonly domainStarter?: boolean;
}

/**
 * What an upgrade does to one definition. `add` — new in the starter; `replace` — in the starter and untouched here;
 * `remove` — dropped by the starter and untouched here; `keep-customized` — changed here, so this organization's
 * version stays; `keep-deleted` — deleted here, not brought back; `keep-in-use` — dropped by the starter, but
 * something still depends on it.
 */
export type UpgradeAction = 'add' | 'replace' | 'remove' | 'keep-customized' | 'keep-deleted' | 'keep-in-use';

/** A step the upgrade's migration brought, queued to run on the existing objects with the organization's next release. */
export interface UpgradeMigrationStep {
  readonly kind: string;
  /** The definition whose objects the step changes. */
  readonly key: string;
  readonly operation: string;
  /** The part of the definition the step is about — an attribute's code. */
  readonly subject?: string;
}

export interface UpgradeReportItem {
  readonly kind: DefinitionKind;
  readonly key: string;
  readonly action: UpgradeAction;
  /** Why a definition was kept, when there is something to say. */
  readonly note?: string;
}

/** The outcome of an upgrade, or of its dry run: drafts the organization's administrator then reviews and releases. */
export interface UpgradeReport {
  readonly dryRun: boolean;
  readonly status: ImportStatus;
  readonly starterId?: string;
  readonly fromVersion?: string;
  readonly toVersion?: string;
  readonly items?: readonly UpgradeReportItem[];
  readonly migrationSteps?: readonly UpgradeMigrationStep[];
  /** Kinds the starter brings that cannot be upgraded definition by definition yet; left as they are. */
  readonly skippedKinds?: readonly string[];
  readonly errors?: readonly ImportError[];
  /** Changes that remain in the application's draft until it is released. */
  readonly warnings?: readonly string[];
}

/** One installable version of a catalog starter. */
export interface CatalogStarterVersion {
  readonly version: string;
  readonly publishedAt?: string;
  readonly status: 'published' | 'deprecated';
}

/** A starter of the catalog, with its installable versions newest first. */
export interface CatalogStarter {
  readonly id: string;
  readonly name: string;
  readonly description?: string;
  readonly author?: string;
  readonly license?: string;
  readonly category?: string;
  readonly tags?: readonly string[];
  readonly versions: readonly CatalogStarterVersion[];
}

/** Orders dotted versions numerically, with a pre-release before its release, matching the backend's upgrade ordering. */
export function compareStarterVersions(a: string, b: string): number {
  const [leftVersion, leftQualifier] = a.split('-', 2);
  const [rightVersion, rightQualifier] = b.split('-', 2);
  const left = leftVersion.split('.').map((part) => Number.parseInt(part, 10) || 0);
  const right = rightVersion.split('.').map((part) => Number.parseInt(part, 10) || 0);
  for (let index = 0; index < Math.max(left.length, right.length); index++) {
    const difference = (left[index] ?? 0) - (right[index] ?? 0);
    if (difference !== 0) return difference;
  }
  if (leftQualifier === rightQualifier) return 0;
  if (leftQualifier === undefined) return 1;
  if (rightQualifier === undefined) return -1;
  return leftQualifier < rightQualifier ? -1 : 1;
}

/** The next catalog version this installed starter may upgrade to, not the full version ceiling on offer. */
export function nextUpgradeVersion(starter: InstalledStarter, catalog: readonly CatalogStarter[]): string | undefined {
  const offeredVersion = starter.offeredVersion;
  if (!starter.upgradeAvailable || !offeredVersion) return undefined;

  const versions = catalog.find((candidate) => candidate.id === starter.starterId)?.versions ?? [];
  return versions.reduce<string | undefined>((next, candidate) => {
    if (
      compareStarterVersions(candidate.version, starter.version) <= 0 ||
      compareStarterVersions(candidate.version, offeredVersion) > 0
    ) {
      return next;
    }
    return next === undefined || compareStarterVersions(candidate.version, next) < 0 ? candidate.version : next;
  }, undefined);
}

/** Which catalog starter, at which version, the user means to install. */
export interface StarterSelection {
  readonly starterId: string;
  readonly version: string;
}

/** True for anything the server answered with an `UpgradeReport` body — a 200 or a 422. */
export function isUpgradeReport(value: unknown): value is UpgradeReport {
  return typeof value === 'object' && value !== null && 'status' in value && 'dryRun' in value;
}

/** True for anything the server answered with an `ImportReport` body — a 200, a 409, a 413 or a 422. */
export function isImportReport(value: unknown): value is ImportReport {
  return typeof value === 'object' && value !== null && 'status' in value && 'dryRun' in value;
}

/** One file of an export, in the order the importer reads them. `kind` is a definition kind, `carried` or `migration`. */
export interface ExportFileEntry {
  readonly path: string;
  readonly kind: string;
}

/** A definition an export leaves out because the organization has no released revision of it. */
export interface ExportLeftOut {
  readonly kind: string;
  readonly key: string;
}

/** What an export would hold and leave out, shown before the file is downloaded. */
export interface ExportReport {
  /** `organization`, or `starter:<id>`. */
  readonly scope: string;
  readonly id: string;
  readonly version: string;
  readonly files: readonly ExportFileEntry[];
  readonly notReleased: readonly ExportLeftOut[];
  /** Files of the installed bundle copied unchanged, because nothing in the organization can rewrite them yet. */
  readonly carried: readonly string[];
  readonly warnings: readonly string[];
}

/**
 * What an import into the draft does to one definition. `add` — new, as a draft; `replace` — differs, its draft is replaced;
 * `unchanged` — the same, no draft; `remove` — in the scope but not in the file, removed as a draft; `keep-in-use` — not in
 * the file, but something depends on it.
 */
export type DraftImportAction = 'add' | 'replace' | 'unchanged' | 'remove' | 'keep-in-use';

export interface DraftImportItem {
  readonly kind: string;
  readonly key: string;
  readonly action: DraftImportAction;
  readonly note?: string;
}

/** Unreleased work in the scope: a draft that differs from its released row, or the queued migration steps (`migration-steps`). */
export interface DraftImportPending {
  readonly kind: string;
  readonly key: string;
  readonly change: 'added' | 'changed' | 'removed' | 'pending';
}

/** A problem the next release would find on the result of the import. */
export interface DraftImportProblem {
  readonly severity: 'error' | 'warning';
  readonly kind?: string;
  readonly key?: string;
  readonly subject?: string;
  readonly message: string;
}

/** The outcome of an import into the draft, or of its dry run. Nothing goes live: the next release carries it out. */
export interface DraftImportReport {
  readonly dryRun: boolean;
  readonly status: ImportStatus;
  /** `organization`, or `starter:<id>`. */
  readonly scope?: string;
  readonly items?: readonly DraftImportItem[];
  readonly pendingDrafts?: readonly DraftImportPending[];
  readonly releaseProblems?: readonly DraftImportProblem[];
  /** How many migration steps the file queued for the next release. */
  readonly migrationSteps?: number;
  readonly errors?: readonly ImportError[];
  readonly warnings?: readonly string[];
}

/** True for anything the server answered with a `DraftImportReport` body — a 200, a 409, a 413 or a 422. */
export function isDraftImportReport(value: unknown): value is DraftImportReport {
  return typeof value === 'object' && value !== null && 'status' in value && 'dryRun' in value;
}
