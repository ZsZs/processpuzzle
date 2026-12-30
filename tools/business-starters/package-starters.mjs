#!/usr/bin/env node
/**
 * Packages Business Starters for the registry bucket, as CI runs it at release.
 * See docs/business-starters/business-starters-design.md §4–§5.
 *
 *   node tools/business-starters/package-starters.mjs \
 *     --source business-starters        # one folder per starter, each with manifest.yaml
 *     --out dist/business-starters      # becomes the bucket's content
 *     [--catalog <current catalog.json>] # what the bucket holds now; omitted means an empty registry
 *     [--published-at <ISO instant>]     # defaults to now
 *
 * For every starter whose manifest version is not in the current catalog it writes
 * `<id>/<version>/bundle.zip` and `<id>/<version>/entry.json` (plus `<id>/icon.*`), and it always writes the
 * merged `catalog.json`. A version the catalog already has is skipped when its bundle is byte-identical
 * — zips are built deterministically for exactly this — and refused when it is not: a published version is
 * immutable, so changed content needs a new version. Uploading `--out` to the bucket is the caller's step.
 *
 * A starter that shares data has a `common/` folder beside its manifest: a second bundle, `kind: common`, id
 * `<starter id>-common`, packaged and versioned on its own (docs/shared-data-commons-concept §5.1).
 *
 * From manifestVersion 3 a starter is a domain starter (docs/business-starters/business-starters-design.md §11): it
 * carries no application, every key it defines starts with its `keyPrefix` and a dash, and `mounts` suggest where its
 * modules go in the customer's application. No two starters of the catalog share a prefix; a starter and its common do.
 *
 * The checks here are structural only (manifest fields, safe paths, listed files present). Whether the
 * definitions import is the dry-run gate's job, against a running backend, before the upload.
 */
import { createHash } from 'node:crypto';
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { dirname, extname, join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { crc32, deflateRawSync } from 'node:zlib';
import { parse, stringify } from 'yaml';

export const CATALOG_VERSION = 1;
export const SUPPORTED_SCHEMA_VERSIONS = [1];
export const SUPPORTED_MANIFEST_VERSIONS = [1, 2, 3];
const COMMON_SUFFIX = '-common';
// What a manifestVersion 2 manifest may say at its top level; BundleReader refuses anything else the same way.
const V2_FIELDS = [
  'manifestVersion', 'kind', 'id', 'name', 'version', 'description', 'category', 'tags', 'author', 'license', 'icon',
  'definitionSchemaVersion', 'platform', 'locales', 'scope', 'common', 'contents', 'migration', 'migrations', 'integrity',
];
// Version 3 adds the domain-starter fields; BundleReader accepts the same.
const V3_FIELDS = [...V2_FIELDS, 'keyPrefix', 'mounts'];
const MOUNT_FIELDS = ['moduleKey', 'basePath', 'nav', 'launcher'];
const NAV_FIELDS = ['icon', 'labelKey', 'children'];
const NAV_ITEM_FIELDS = ['id', 'label', 'labelKey', 'icon', 'routePath', 'children'];
const LAUNCHER_FIELDS = ['image', 'titleKey', 'subtitleKey', 'contentKeys', 'link'];
const KEY_PREFIX = /^[a-z][a-z0-9]{1,15}$/;
const BASE_PATH = /^[a-z0-9]+(-[a-z0-9]+)*(\/[a-z0-9]+(-[a-z0-9]+)*)*$/;
const NAV_ITEM_ID = /^[A-Za-z0-9][A-Za-z0-9_-]*$/;
const MODULE_ASSET = 'module:';
// The groups whose keys the packager reads to check the prefix early: the list field and the key of each entry, as
// the feature's import participant reads them. The importer checks every kind again, calculations included.
const KEYED_GROUPS = {
  entities: ['entityDefinitions', 'code'],
  states: ['stateMachines', 'entityName'],
  rules: ['rules', 'id'],
  chats: ['chat-definitions', 'key'],
  modules: ['moduleDefinitions', 'key'],
  events: ['event-definitions', 'id'],
  recognitionProfiles: ['recognitionProfiles', 'entityName'],
};
const CONTENT_GROUPS = [
  'entities', 'states', 'rules', 'calculations', 'widgets', 'chats', 'documents', 'workflows', 'modules', 'apps', 'translations',
  'assets', 'events', 'calendarDefinitions', 'recognitionProfiles', 'records',
];
// What the files of the last two groups say about where they belong, as BundleOwnedPath in base-app-backend reads it.
const OWNED_GROUPS = ['translations', 'assets'];
const OWNER_KINDS = ['apps', 'modules'];
const SAFE_PATH = /^[A-Za-z0-9_-][A-Za-z0-9._-]*(\/[A-Za-z0-9_-][A-Za-z0-9._-]*)*$/;
const ID = /^[a-z0-9]+(-[a-z0-9]+)*$/;
const SEMVER = /^\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?$/;

export class StarterError extends Error {}

export const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex');

/** The manifest of one starter folder, validated, with the bundle-relative paths of every file it lists. */
export function readStarter(folder) {
  const manifestPath = join(folder, 'manifest.yaml');
  if (!existsSync(manifestPath)) throw new StarterError(`${folder}: no manifest.yaml`);
  const manifest = parse(readFileSync(manifestPath, 'utf8')) ?? {};
  const where = `${folder}/manifest.yaml`;

  checkIdentity(manifest, where);
  const contents = manifest.contents ?? {};
  const files = contentFiles(contents, where);
  checkCommons(manifest, folder, where);
  for (const path of manifest.migrations ?? []) checkMigration(folder, path, where);
  const extras = [manifest.icon, manifest.migration, ...(manifest.migrations ?? [])].filter(Boolean);
  for (const path of [...files, ...extras]) {
    if (!SAFE_PATH.test(path) || path.split('/').includes('..')) throw new StarterError(`${where}: unsafe path '${path}'`);
    if (!existsSync(join(folder, path))) throw new StarterError(`${where}: lists '${path}', which does not exist`);
  }
  checkDomainStarter(manifest, folder, where);
  checkOwnedFiles(folder, contents, where);
  return { manifest, files: [...new Set([...files, ...extras])].sort() };
}

function checkIdentity(manifest, where) {
  if (!ID.test(manifest.id ?? '')) throw new StarterError(`${where}: 'id' must be a kebab-case slug`);
  if (!SEMVER.test(manifest.version ?? '')) throw new StarterError(`${where}: 'version' must be semver`);
  if (!manifest.name) throw new StarterError(`${where}: 'name' is required`);
  if (!SUPPORTED_SCHEMA_VERSIONS.includes(manifest.definitionSchemaVersion)) {
    throw new StarterError(`${where}: unsupported definitionSchemaVersion ${manifest.definitionSchemaVersion}`);
  }
  for (const removed of ['requires', 'seedData', 'install', 'conflictsWith']) {
    if (removed in manifest) throw new StarterError(`${where}: '${removed}' is not supported — a starter is all or nothing`);
  }
}

function contentFiles(contents, where) {
  const files = [];
  for (const [group, paths] of Object.entries(contents)) {
    if (!CONTENT_GROUPS.includes(group)) throw new StarterError(`${where}: unknown contents group '${group}'`);
    files.push(...(paths ?? []));
  }
  if (files.length === 0) throw new StarterError(`${where}: 'contents' lists no definition file`);
  return files;
}

/**
 * A migration file, `migrations/<from>-to-<to>.yaml`, with the same rules as MigrationFile in base-starter-backend: the
 * name tells the versions, the file says the same, they are in order, and each step has a kind, a key and an operation.
 */
function checkMigration(folder, path, where) {
  const named = /^migrations\/([^/]+?)-to-([^/]+)\.yaml$/.exec(path);
  if (!named) throw new StarterError(`${where}: '${path}' must be migrations/<from>-to-<to>.yaml`);
  const migration = (existsSync(join(folder, path)) ? parse(readFileSync(join(folder, path), 'utf8')) : null)?.migration;
  if (!migration) return; // a missing file is reported with the other listed files
  if (migration.from !== named[1] || migration.to !== named[2]) {
    throw new StarterError(`${where}: '${path}' is named for ${named[1]} → ${named[2]} but says ${migration.from} → ${migration.to}`);
  }
  if (compareVersions(migration.from, migration.to) >= 0) throw new StarterError(`${where}: '${path}' must go to a newer version`);
  (migration.steps ?? []).forEach((step, index) => {
    if (!step?.kind || !step?.key || !step?.operation) {
      throw new StarterError(`${where}: step ${index + 1} of '${path}' needs a kind, a key and an operation`);
    }
  });
}

/** The commons fields of manifestVersion 2, with the same rules as BundleReader in base-starter-backend. */
function checkCommons(manifest, folder, where) {
  const version = manifest.manifestVersion ?? 1;
  if (!SUPPORTED_MANIFEST_VERSIONS.includes(version)) throw new StarterError(`${where}: unsupported manifestVersion ${version}`);
  checkFieldsNeedVersion(manifest, version, where);
  if (version < 2) return;
  checkKnownFields(manifest, version >= 3 ? V3_FIELDS : V2_FIELDS, where);
  // An export is what a designer downloads (design §12): a backup or the raw material of a starter, never a starter.
  if (manifest.kind === 'export') {
    throw new StarterError(`${where}: an export of an organization is not a starter and is never published`);
  }
  if (manifest.scope !== undefined) {
    throw new StarterError(`${where}: 'scope' belongs to a manifest of kind 'export', which is not published`);
  }
  if (manifest.kind !== undefined && !['starter', 'common'].includes(manifest.kind)) {
    throw new StarterError(`${where}: unknown kind '${manifest.kind}'`);
  }
  if (manifest.kind === 'common') checkCommonManifest(manifest, where);
  else if (manifest.common) checkTenantCommon(manifest, folder, where);
}

/** A field a manifest version predates is refused: the commons fields need 2, the domain-starter fields 3. */
function checkFieldsNeedVersion(manifest, version, where) {
  const needs = [[2, ['kind', 'common', 'migrations']], [3, ['keyPrefix', 'mounts']]];
  for (const [since, fields] of needs) {
    if (version >= since) continue;
    for (const field of fields) {
      if (field in manifest) throw new StarterError(`${where}: '${field}' needs manifestVersion ${since}`);
    }
  }
}

function checkKnownFields(manifest, fields, where) {
  for (const field of Object.keys(manifest)) {
    if (!fields.includes(field)) throw new StarterError(`${where}: unknown field '${field}'`);
  }
}

function checkCommonManifest(manifest, where) {
  if (!manifest.id.endsWith(COMMON_SUFFIX) || manifest.id === COMMON_SUFFIX.slice(1)) {
    throw new StarterError(`${where}: a common's id must be '<starter id>${COMMON_SUFFIX}'`);
  }
  if (manifest.common) throw new StarterError(`${where}: a common has no 'common' block of its own`);
}

function checkTenantCommon(manifest, folder, where) {
  for (const field of Object.keys(manifest.common)) {
    if (!['id', 'minVersion'].includes(field)) throw new StarterError(`${where}: unknown field 'common.${field}'`);
  }
  if (manifest.common.id !== `${manifest.id}${COMMON_SUFFIX}`) {
    throw new StarterError(`${where}: 'common.id' must be '${manifest.id}${COMMON_SUFFIX}'`);
  }
  if (!SEMVER.test(manifest.common.minVersion ?? '')) throw new StarterError(`${where}: 'common.minVersion' must be semver`);
  // Authored side by side: the tenant cannot ask for a common version this very folder does not have.
  const commonManifest = join(folder, 'common', 'manifest.yaml');
  if (!existsSync(commonManifest)) return;
  const common = parse(readFileSync(commonManifest, 'utf8')) ?? {};
  if (common.version && compareVersions(common.version, manifest.common.minVersion) < 0) {
    throw new StarterError(`${where}: needs ${manifest.common.id} ${manifest.common.minVersion}, and common/ is at ${common.version}`);
  }
  if (manifest.keyPrefix && common.keyPrefix !== manifest.keyPrefix) {
    throw new StarterError(`${where}: common/ must declare the starter's keyPrefix '${manifest.keyPrefix}'`);
  }
}

/**
 * A manifestVersion 3 manifest is a domain starter: a key prefix, no application, keys under the prefix, and mounts
 * that name the starter's own modules. The same rules as BundleReader and KeyPrefixRules in base-starter-backend.
 */
function checkDomainStarter(manifest, folder, where) {
  if ((manifest.manifestVersion ?? 1) < 3) return;
  const contents = manifest.contents ?? {};
  if (!KEY_PREFIX.test(manifest.keyPrefix ?? '')) {
    throw new StarterError(`${where}: 'keyPrefix' must be 2 to 16 lower-case letters and digits, starting with a letter`);
  }
  if ('apps' in contents) {
    throw new StarterError(`${where}: a manifestVersion 3 starter carries no application ('apps'); mount its modules with 'mounts'`);
  }
  checkOwnedPaths(contents, where);
  const modules = checkKeysUnderPrefix(manifest, contents, folder, where);
  checkModuleScopes(manifest, modules, where);
  if (manifest.kind === 'common' && (manifest.mounts ?? []).length > 0) {
    throw new StarterError(`${where}: a common is mounted nowhere, so it has no 'mounts'`);
  }
  checkMounts(manifest.mounts ?? [], modules, contents, where);
}

/** Translations and assets of an application are not a domain starter's: a path under 'apps' is refused. */
function checkOwnedPaths(contents, where) {
  for (const group of OWNED_GROUPS) {
    for (const path of contents[group] ?? []) {
      if (path.split('/')[1] === 'apps') throw new StarterError(`${where}: '${path}' belongs to an application; give it to a module`);
    }
  }
}

/** Every key the keyed groups define starts with the starter's prefix; returns the modules by key. */
function checkKeysUnderPrefix(manifest, contents, folder, where) {
  const modules = new Map();
  for (const [group, [list, keyField]] of Object.entries(KEYED_GROUPS)) {
    for (const path of contents[group] ?? []) {
      const entries = parse(readFileSync(join(folder, path), 'utf8'))?.[list] ?? [];
      checkEntryKeys(entries, keyField, `${manifest.keyPrefix}-`, path, where, group === 'modules' ? modules : null);
    }
  }
  return modules;
}

/** The keys of one file's entries start with the prefix; the module entries are collected when `modules` is given. */
function checkEntryKeys(entries, keyField, prefix, path, where, modules) {
  for (const entry of entries) {
    const key = entry?.[keyField];
    if (typeof key !== 'string') continue; // the importer reports a definition without a key
    if (!key.startsWith(prefix)) throw new StarterError(`${where}: '${key}' in '${path}' does not start with '${prefix}'`);
    modules?.set(key, entry);
  }
}

function checkModuleScopes(manifest, modules, where) {
  for (const [key, module] of modules) {
    const scope = module.translocoScope ?? key.replaceAll('-', '_');
    if (!scope.startsWith(`${manifest.keyPrefix}_`)) {
      throw new StarterError(`${where}: module '${key}' has the transloco scope '${scope}', which does not start with '${manifest.keyPrefix}_'`);
    }
  }
}

function checkMounts(mounts, modules, contents, where) {
  const named = new Set();
  const paths = new Set();
  mounts.forEach((mount, index) => {
    const at = `${where}: mounts[${index}]`;
    unknownFields(mount, MOUNT_FIELDS, at);
    if (!modules.has(mount.moduleKey)) throw new StarterError(`${at} names '${mount.moduleKey}', which the starter does not define`);
    if (named.has(mount.moduleKey)) throw new StarterError(`${at} names '${mount.moduleKey}' a second time`);
    named.add(mount.moduleKey);
    if (!BASE_PATH.test(mount.basePath ?? '') || paths.has(mount.basePath)) {
      throw new StarterError(`${at} needs a 'basePath' of its own, of lower-case segments such as plan-race`);
    }
    paths.add(mount.basePath);
    if (mount.nav !== undefined) {
      unknownFields(mount.nav, NAV_FIELDS, `${at}.nav`);
      if (!mount.nav.labelKey) throw new StarterError(`${at}.nav needs a 'labelKey'`);
      checkNavItems(mount.nav.children, `${at}.nav.children`, new Set());
    }
    if (mount.launcher !== undefined) checkLauncher(mount, contents, `${at}.launcher`);
  });
  // A starter may bring several modules, but adds one sidenav entry and one launcher card, not one per module.
  const entries = mounts.filter((mount) => mount.nav !== undefined || mount.launcher !== undefined).map((mount) => mount.moduleKey);
  if (entries.length > 1) {
    throw new StarterError(
      `${where}: only one mount may carry a 'nav' or a 'launcher' (one sidenav entry and one launcher card), but ${entries.join(', ')} all do; ` +
        `give the other modules mounts without them`,
    );
  }
}

function checkNavItems(items, at, ids) {
  if (items === undefined || items === null) return;
  if (!Array.isArray(items)) throw new StarterError(`${at} must be a list`);
  items.forEach((item, index) => {
    const itemAt = `${at}[${index}]`;
    unknownFields(item, NAV_ITEM_FIELDS, itemAt);
    if (typeof item.id !== 'string' || !NAV_ITEM_ID.test(item.id) || ids.has(item.id)) {
      throw new StarterError(`${itemAt} has a nav child with a missing, invalid or duplicate 'id'`);
    }
    ids.add(item.id);
    if (typeof item.label !== 'string' || !item.label.trim()) {
      throw new StarterError(`${itemAt} has a nav child without a 'label'`);
    }
    if (item.routePath !== undefined && item.routePath !== null
      && !isValidNavRoutePath(item.routePath)) {
      throw new StarterError(`${itemAt} has a nav child with an invalid relative 'routePath'`);
    }
    checkNavItems(item.children, `${itemAt}.children`, ids);
  });
}

function isValidNavRoutePath(path) {
  return typeof path === 'string'
    && path.split('/').every(isValidNavRouteSegment);
}

function isValidNavRouteSegment(segment) {
  return isValidNavRouteParameter(segment) || isValidNavRouteSlug(segment);
}

function isValidNavRouteParameter(segment) {
  if (segment.length < 2 || segment[0] !== ':' || !isAsciiLetter(segment[1])) return false;
  for (let index = 2; index < segment.length; index++) {
    if (!isAsciiLetter(segment[index]) && !isAsciiDigit(segment[index])) return false;
  }
  return true;
}

function isValidNavRouteSlug(segment) {
  if (segment.length === 0 || !isAsciiLowercaseOrDigit(segment[0])
    || !isAsciiLowercaseOrDigit(segment[segment.length - 1])) return false;
  let previousHyphen = false;
  for (const character of segment) {
    if (isAsciiLowercaseOrDigit(character)) previousHyphen = false;
    else if (character === '-' && !previousHyphen) previousHyphen = true;
    else return false;
  }
  return true;
}

function isAsciiLetter(character) {
  return character >= 'a' && character <= 'z' || character >= 'A' && character <= 'Z';
}

function isAsciiLowercaseOrDigit(character) {
  return character >= 'a' && character <= 'z' || isAsciiDigit(character);
}

function isAsciiDigit(character) {
  return character >= '0' && character <= '9';
}

function checkLauncher(mount, contents, at) {
  const { launcher } = mount;
  unknownFields(launcher, LAUNCHER_FIELDS, at);
  if (!launcher.titleKey) throw new StarterError(`${at} needs a 'titleKey'`);
  if (launcher.image === undefined) return;
  if (!launcher.image.startsWith(MODULE_ASSET)) throw new StarterError(`${at}: the image is an asset of the module, '${MODULE_ASSET}<path>'`);
  const asset = `assets/modules/${mount.moduleKey}/${launcher.image.slice(MODULE_ASSET.length)}`;
  if (!(contents.assets ?? []).includes(asset)) throw new StarterError(`${at}: the image '${launcher.image}' needs '${asset}' listed under assets`);
}

function unknownFields(object, allowed, at) {
  if (object === null || typeof object !== 'object' || Array.isArray(object)) throw new StarterError(`${at} must be a mapping`);
  for (const field of Object.keys(object)) {
    if (!allowed.includes(field)) throw new StarterError(`${at}: unknown field '${field}'`);
  }
}

/**
 * No two starters share a key prefix — it is what keeps their keys apart in an organization that installs both. A
 * starter and its common are one starter here. `catalog` knows the published starters, `manifests` the ones in hand.
 */
export function checkPrefixes(catalog, manifests) {
  const owners = new Map();
  const claim = (prefix, id) => {
    if (!prefix) return;
    const starter = id.endsWith(COMMON_SUFFIX) ? id.slice(0, -COMMON_SUFFIX.length) : id;
    const owner = owners.get(prefix);
    if (owner && owner !== starter) throw new StarterError(`${id}: the keyPrefix '${prefix}' is already ${owner}'s`);
    owners.set(prefix, starter);
  };
  for (const starter of catalog?.starters ?? []) claim(starter.keyPrefix, starter.id);
  for (const manifest of manifests) claim(manifest.keyPrefix, manifest.id);
}

/**
 * The files of `translations` and `assets` are `<group>/<apps|modules>/<owner>/<path>`, and the owner is a module or
 * app the same starter defines: the importer refuses anything else, so it is refused here before it is published.
 * A translation is `<locale>.json` straight under its module — an application has no translation store.
 */
function checkOwnedFiles(folder, contents, where) {
  const defined = definedOwners(folder, contents);
  for (const group of OWNED_GROUPS) {
    for (const path of contents[group] ?? []) checkOwnedPath(group, path, defined, where);
  }
}

function definedOwners(folder, contents) {
  const defined = { apps: new Set(), modules: new Set() };
  for (const path of contents.modules ?? []) {
    for (const module of parse(readFileSync(join(folder, path), 'utf8'))?.moduleDefinitions ?? []) defined.modules.add(module?.key);
  }
  for (const path of contents.apps ?? []) {
    for (const app of parse(readFileSync(join(folder, path), 'utf8'))?.appDefinitions ?? []) defined.apps.add(app?.id);
  }
  return defined;
}

function checkOwnedPath(group, path, defined, where) {
  const [, ownerKind, owner, ...rest] = path.split('/');
  if (!OWNER_KINDS.includes(ownerKind) || !owner || rest.length === 0) {
    throw new StarterError(`${where}: '${path}' must be <dir>/<apps|modules>/<owner>/<path>`);
  }
  if (!defined[ownerKind].has(owner)) {
    throw new StarterError(`${where}: '${path}' belongs to ${ownerKind.slice(0, -1)} '${owner}', which the starter does not define`);
  }
  if (group === 'translations' && (rest.length !== 1 || !rest[0].endsWith('.json'))) {
    throw new StarterError(`${where}: '${path}' must be <dir>/${ownerKind}/${owner}/<locale>.json`);
  }
}

/**
 * A zip of `entries` (path → bytes), deflated, byte-identical for identical input: entries sorted, a fixed
 * timestamp, no extra fields. Node has deflate and crc32 but no zip writer, and the format is small enough
 * not to warrant a dependency.
 */
export function zip(entries) {
  const DOS_TIME = 0; // 00:00:00
  const DOS_DATE = (2000 - 1980) << 9 | 1 << 5 | 1; // 2000-01-01
  const locals = [];
  const centrals = [];
  let offset = 0;
  for (const name of Object.keys(entries).sort()) {
    const data = entries[name];
    const nameBytes = Buffer.from(name, 'utf8');
    const deflated = deflateRawSync(data, { level: 9 });
    const crc = crc32(data);

    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(20, 4); // version needed
    local.writeUInt16LE(0x0800, 6); // UTF-8 names
    local.writeUInt16LE(8, 8); // deflate
    local.writeUInt16LE(DOS_TIME, 10);
    local.writeUInt16LE(DOS_DATE, 12);
    local.writeUInt32LE(crc, 14);
    local.writeUInt32LE(deflated.length, 18);
    local.writeUInt32LE(data.length, 22);
    local.writeUInt16LE(nameBytes.length, 26);
    local.writeUInt16LE(0, 28);
    locals.push(local, nameBytes, deflated);

    const central = Buffer.alloc(46);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(20, 4); // version made by
    central.writeUInt16LE(20, 6);
    central.writeUInt16LE(0x0800, 8);
    central.writeUInt16LE(8, 10);
    central.writeUInt16LE(DOS_TIME, 12);
    central.writeUInt16LE(DOS_DATE, 14);
    central.writeUInt32LE(crc, 16);
    central.writeUInt32LE(deflated.length, 20);
    central.writeUInt32LE(data.length, 24);
    central.writeUInt16LE(nameBytes.length, 28);
    central.writeUInt32LE(offset, 42);
    centrals.push(central, nameBytes);

    offset += local.length + nameBytes.length + deflated.length;
  }
  const centralSize = centrals.reduce((size, part) => size + part.length, 0);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(Object.keys(entries).length, 8);
  end.writeUInt16LE(Object.keys(entries).length, 10);
  end.writeUInt32LE(centralSize, 12);
  end.writeUInt32LE(offset, 16);
  return Buffer.concat([...locals, ...centrals, end]);
}

/** The bundle of one starter: its files, and its manifest with the integrity hashes CI is meant to write. */
export function bundleOf(folder) {
  const { manifest, files } = readStarter(folder);
  const entries = {};
  const hashes = {};
  for (const path of files) {
    entries[path] = readFileSync(join(folder, path));
    hashes[path] = sha256(entries[path]);
  }
  const packaged = { ...manifest, integrity: { algorithm: 'sha256', files: hashes } };
  entries['manifest.yaml'] = Buffer.from(stringify(packaged), 'utf8');
  const bytes = zip(entries);
  return { manifest, bytes, sha256: sha256(bytes) };
}

/** Packages every starter under `source` into `out`, merging into `catalog`; returns what it did. */
export function packageStarters({ source, out, catalog, publishedAt }) {
  const merged = structuredClone(catalog ?? { catalogVersion: CATALOG_VERSION, starters: [] });
  merged.catalogVersion = CATALOG_VERSION;
  merged.starters ??= [];
  const published = [];
  const skipped = [];

  const folders = readdirSync(source)
    .map((name) => join(source, name))
    .filter((path) => statSync(path).isDirectory() && existsSync(join(path, 'manifest.yaml')))
    .sort()
    // A starter's common is a bundle of its own, authored in the starter's folder.
    .flatMap((path) => (existsSync(join(path, 'common', 'manifest.yaml')) ? [path, join(path, 'common')] : [path]));
  const bundles = folders.map((folder) => ({ folder, ...bundleOf(folder) }));
  checkPrefixes(merged, bundles.map((bundle) => bundle.manifest));
  for (const { folder, manifest, bytes, sha256: hash } of bundles) {
    let starter = merged.starters.find((candidate) => candidate.id === manifest.id);
    const existing = starter?.versions?.find((version) => version.version === manifest.version);
    if (existing) {
      if (existing.sha256 !== hash) {
        throw new StarterError(`${manifest.id} ${manifest.version} is already published with different content; raise its version`);
      }
      skipped.push(`${manifest.id}@${manifest.version}`);
      continue;
    }

    const bundlePath = `${manifest.id}/${manifest.version}/bundle.zip`;
    const entry = {
      version: manifest.version,
      publishedAt,
      status: 'published',
      definitionSchemaVersion: manifest.definitionSchemaVersion,
      sha256: hash,
      bundle: bundlePath,
    };
    mkdirSync(join(out, dirname(bundlePath)), { recursive: true });
    writeFileSync(join(out, bundlePath), bytes);
    writeFileSync(join(out, manifest.id, manifest.version, 'entry.json'), JSON.stringify({ id: manifest.id, ...entry }, null, 2) + '\n');

    let icon = starter?.icon;
    if (manifest.icon) {
      icon = `${manifest.id}/icon${extname(manifest.icon)}`;
      copyFileSync(join(folder, manifest.icon), join(out, icon));
    }
    // The starter's own fields follow its newest manifest; a new version of an old starter may rename it.
    const fields = {
      id: manifest.id,
      name: manifest.name,
      description: manifest.description,
      author: manifest.author,
      license: manifest.license,
      category: manifest.category,
      tags: manifest.tags,
      keyPrefix: manifest.keyPrefix,
      icon,
    };
    if (!starter) {
      starter = { ...fields, versions: [] };
      merged.starters.push(starter);
    } else if (!starter.versions.some((version) => compareVersions(version.version, manifest.version) > 0)) {
      Object.assign(starter, fields);
    }
    starter.versions.push(entry);
    published.push(`${manifest.id}@${manifest.version}`);
  }

  const yanked = applyYanks(merged, readYanks(source));
  merged.starters.sort((left, right) => left.id.localeCompare(right.id));
  mkdirSync(out, { recursive: true });
  writeFileSync(join(out, 'catalog.json'), JSON.stringify(merged, null, 2) + '\n');
  return { published, skipped, yanked, catalog: merged };
}

/**
 * The yanks the source declares: `yanked.yaml` at the source root, mapping a starter or common id to its versions, for
 * example `sail-race-control-common: [0.1.14]`. A yanked version leaves the catalog's installable versions, so an upgrade
 * skips it, while the bundle stays in the bucket for organizations that applied it. Changing this file changes no bundle,
 * so it can yank a published version without republishing anything.
 */
export function readYanks(source) {
  const file = join(source, 'yanked.yaml');
  if (!existsSync(file)) return {};
  const yanks = parse(readFileSync(file, 'utf8')) ?? {};
  if (typeof yanks !== 'object' || Array.isArray(yanks)) throw new StarterError(`${file}: expected a map of starter id to versions`);
  return yanks;
}

/** Marks each listed version of the catalog yanked. A version the catalog does not have is refused, not ignored. */
export function applyYanks(catalog, yanks) {
  const changed = [];
  for (const [id, versions] of Object.entries(yanks)) {
    const starter = catalog.starters.find((candidate) => candidate.id === id);
    for (const version of Array.isArray(versions) ? versions : []) {
      const entry = starter?.versions?.find((candidate) => candidate.version === String(version));
      if (!entry) throw new StarterError(`yanked.yaml names ${id} ${version}, which the catalog does not have`);
      if (entry.status !== 'yanked') changed.push(`${id}@${version}`);
      entry.status = 'yanked';
    }
  }
  return changed;
}

/** Same order as StarterVersions in base-starter-backend: numeric, a pre-release before its release. */
export function compareVersions(left, right) {
  const [leftCore, leftPre] = left.split(/-(.*)/s);
  const [rightCore, rightPre] = right.split(/-(.*)/s);
  const leftParts = leftCore.split('.').map(Number);
  const rightParts = rightCore.split('.').map(Number);
  for (let index = 0; index < Math.max(leftParts.length, rightParts.length); index++) {
    const difference = (leftParts[index] ?? 0) - (rightParts[index] ?? 0);
    if (difference !== 0) return difference;
  }
  if (leftPre === rightPre) return 0;
  if (leftPre === undefined) return 1;
  if (rightPre === undefined) return -1;
  return leftPre.localeCompare(rightPre);
}

function main(argv) {
  const args = {};
  for (let index = 0; index < argv.length; index += 2) args[argv[index].replace(/^--/, '')] = argv[index + 1];
  if (!args.source || !args.out) {
    console.error('usage: package-starters.mjs --source <dir> --out <dir> [--catalog <catalog.json>] [--published-at <ISO>]');
    process.exit(2);
  }
  const catalog = args.catalog && existsSync(args.catalog) ? JSON.parse(readFileSync(args.catalog, 'utf8')) : undefined;
  try {
    const result = packageStarters({ source: args.source, out: args.out, catalog, publishedAt: args['published-at'] ?? new Date().toISOString() });
    console.log(`published: ${result.published.join(', ') || '—'}`);
    console.log(`unchanged: ${result.skipped.join(', ') || '—'}`);
    console.log(`yanked: ${result.yanked.join(', ') || '—'}`);
  } catch (error) {
    if (!(error instanceof StarterError)) throw error;
    console.error(error.message);
    process.exit(1);
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main(process.argv.slice(2));
