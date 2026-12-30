// Run: node --test tools/business-starters/
import assert from 'node:assert/strict';
import { cpSync, mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { test } from 'node:test';
import { StarterError, applyYanks, checkPrefixes, packageStarters, readStarter } from './package-starters.mjs';

const HEAD = `manifestVersion: 3
id: inventory
name: Inventory
version: 1.0.0
definitionSchemaVersion: 1
keyPrefix: inv
`;
const CONTENTS = `contents:
  entities:
    - entities/e.yaml
  modules:
    - modules/m.yaml
  assets:
    - assets/modules/inv-stock/launcher.svg
`;
const NESTED_NAV = `    nav:
      icon: inventory
      labelKey: nav.title
      children:
        - id: plan-race
          label: Plan Race
          labelKey: route.plan
          routePath: plan-race
          children:
            - id: races
              label: Races
              labelKey: route.races
              routePath: race2/:Boat2
`;
const MOUNT = `mounts:
  - moduleKey: inv-stock
    basePath: stock
    nav: { icon: inventory, labelKey: nav.title }
    launcher: { image: 'module:launcher.svg', titleKey: launcher.title }
`;

function starter(files) {
  const folder = mkdtempSync(join(tmpdir(), 'starter-'));
  const all = {
    'entities/e.yaml': 'entityDefinitions:\n  - code: inv-item\n',
    'modules/m.yaml': 'moduleDefinitions:\n  - key: inv-stock\n',
    'assets/modules/inv-stock/launcher.svg': '<svg/>',
    ...files,
  };
  for (const [path, content] of Object.entries(all)) {
    mkdirSync(dirname(join(folder, path)), { recursive: true });
    writeFileSync(join(folder, path), content);
  }
  return folder;
}

const refusalContaining = (message) => (error) =>
  error instanceof StarterError && error.message.includes(message);

test('a domain starter with prefixed keys and mounts is accepted', () => {
  const { manifest } = readStarter(starter({ 'manifest.yaml': HEAD + CONTENTS + MOUNT }));
  assert.equal(manifest.keyPrefix, 'inv');
});

test('nested nav items with module-relative routes are accepted', () => {
  const nestedMount = MOUNT.replace('    nav: { icon: inventory, labelKey: nav.title }\n', NESTED_NAV);
  const { manifest } = readStarter(starter({ 'manifest.yaml': HEAD + CONTENTS + nestedMount }));

  assert.equal(manifest.mounts[0].nav.children[0].children[0].routePath, 'race2/:Boat2');
});

test('malformed nested nav items are refused', () => {
  const manifestWith = (nav) => HEAD + CONTENTS + MOUNT.replace('    nav: { icon: inventory, labelKey: nav.title }\n', nav);

  assert.throws(() => readStarter(starter({
    'manifest.yaml': manifestWith(NESTED_NAV.replace('routePath: race2/:Boat2', 'routePath: ../race2/:Boat2')),
  })), refusalContaining("invalid relative 'routePath'"));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': manifestWith(NESTED_NAV.replace('routePath: race2/:Boat2', 'routePath: race--course')),
  })), refusalContaining("invalid relative 'routePath'"));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': manifestWith(NESTED_NAV.replace('routePath: race2/:Boat2', 'routePath: race2/:1bad')),
  })), refusalContaining("invalid relative 'routePath'"));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': manifestWith(NESTED_NAV.replace('              label: Races\n', '')),
  })), refusalContaining("without a 'label'"));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': manifestWith(NESTED_NAV.replace('              routePath: race', '              extra: race')),
  })), refusalContaining("unknown field 'extra'"));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': manifestWith(NESTED_NAV.replace('id: races', 'id: plan-race')),
  })), refusalContaining("duplicate 'id'"));
});

test('a key outside the prefix is refused', () => {
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS,
    'entities/e.yaml': 'entityDefinitions:\n  - code: item\n',
  })), refusalContaining("'item'"));
});

test('a recognition profile of a prefixed entity type is accepted, one of another prefix is refused', () => {
  const profiles = 'contents:\n  recognitionProfiles:\n    - profiles/p.yaml\n';
  const { manifest } = readStarter(starter({
    'manifest.yaml': HEAD + profiles,
    'profiles/p.yaml': 'recognitionProfiles:\n  - entityName: inv-item\n',
  }));
  assert.deepEqual(manifest.contents.recognitionProfiles, ['profiles/p.yaml']);
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + profiles,
    'profiles/p.yaml': 'recognitionProfiles:\n  - entityName: boat\n',
  })), refusalContaining("'boat'"));
});

test('calendar definitions are included in starter bundle content', () => {
  const calendarDefinitions = '  calendarDefinitions:\n    - calendar-definitions/public-events.yaml\n';
  const { files } = readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS + calendarDefinitions,
    'calendar-definitions/public-events.yaml': 'calendar-definitions: []\n',
  }));

  assert.ok(files.includes('calendar-definitions/public-events.yaml'));
});

test('an event key outside the prefix is refused', () => {
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + 'contents:\n  events:\n    - events/e.yaml\n',
    'events/e.yaml': 'event-definitions:\n  - id: RaceAnnounced\n',
  })), refusalContaining("'RaceAnnounced'"));
});

test('a module scope outside the prefix is refused', () => {
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS,
    'modules/m.yaml': 'moduleDefinitions:\n  - key: inv-stock\n    translocoScope: stock\n',
  })), refusalContaining("transloco scope 'stock'"));
});

test('an application is refused, as are the files it owns', () => {
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS + '  apps:\n    - apps/a.yaml\n',
    'apps/a.yaml': 'appDefinitions: []\n',
  })), refusalContaining('no application'));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS + '  translations:\n    - translations/apps/app/en.json\n',
    'translations/apps/app/en.json': '{}',
  })), refusalContaining('belongs to an application'));
});

test('a bad prefix or a bad mount is refused', () => {
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD.replace('keyPrefix: inv', 'keyPrefix: in-v') + CONTENTS,
  })), refusalContaining("'keyPrefix'"));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS + MOUNT.replace('inv-stock', 'inv-other'),
  })), refusalContaining('does not define'));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS + MOUNT.replace('basePath: stock', 'basePath: Stock'),
  })), refusalContaining("'basePath'"));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS + MOUNT.replace('module:launcher.svg', 'app:launcher.svg'),
  })), refusalContaining('asset of the module'));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS + MOUNT.replace('module:launcher.svg', 'module:other.svg'),
  })), refusalContaining('listed under assets'));
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD + CONTENTS + MOUNT.replace('labelKey', 'label'),
  })), refusalContaining("unknown field 'label'"));
});

test('a starter adds one sidenav entry and one launcher card, however many modules it mounts', () => {
  const second = { 'modules/m.yaml': 'moduleDefinitions:\n  - key: inv-stock\n  - key: inv-orders\n' };
  const routeOnly = '  - moduleKey: inv-orders\n    basePath: orders\n';
  const withNav = '  - moduleKey: inv-orders\n    basePath: orders\n    nav: { icon: list, labelKey: nav.title }\n';
  const withCard = '  - moduleKey: inv-orders\n    basePath: orders\n    launcher: { titleKey: launcher.title }\n';
  const manifest = (extra) => HEAD + CONTENTS + MOUNT + extra;

  const routeOnlyResult = readStarter(starter({ ...second, 'manifest.yaml': manifest(routeOnly) }));
  assert.equal(routeOnlyResult.manifest.mounts.length, 2);
  assert.throws(() => readStarter(starter({ ...second, 'manifest.yaml': manifest(withNav) })),
    refusalContaining("only one mount may carry a 'nav' or a 'launcher'"));
  assert.throws(() => readStarter(starter({ ...second, 'manifest.yaml': manifest(withCard) })),
    refusalContaining('inv-stock, inv-orders all do'));
});

test('keyPrefix and mounts need manifestVersion 3', () => {
  assert.throws(() => readStarter(starter({
    'manifest.yaml': HEAD.replace('manifestVersion: 3', 'manifestVersion: 2') + CONTENTS,
  })), refusalContaining("'keyPrefix' needs manifestVersion 3"));
});

test('a prefix belongs to one starter, and to its common', () => {
  assert.throws(() => checkPrefixes({ starters: [{ id: 'other', keyPrefix: 'inv' }] }, [{ id: 'inventory', keyPrefix: 'inv' }]), StarterError);
  checkPrefixes({ starters: [{ id: 'inventory', keyPrefix: 'inv' }] }, [{ id: 'inventory-common', keyPrefix: 'inv' }]);
});

test('packaging refuses two starters with one prefix', () => {
  const source = mkdtempSync(join(tmpdir(), 'source-'));
  for (const id of ['inventory', 'stock']) {
    const folder = starter({ 'manifest.yaml': (HEAD + CONTENTS).replace('id: inventory', `id: ${id}`) });
    cpSync(folder, join(source, id), { recursive: true });
  }
  const out = mkdtempSync(join(tmpdir(), 'out-'));
  assert.throws(() => packageStarters({ source, out, publishedAt: '2026-11-19T00:00:00Z' }), /already/);
});

test('an export of an organization is never published', () => {
  const exported = HEAD.replace('manifestVersion: 3', 'manifestVersion: 2\nkind: export\nscope: organization')
    .replace('keyPrefix: inv\n', '');
  assert.throws(() => readStarter(starter({ 'manifest.yaml': exported + CONTENTS })),
    refusalContaining('is not a starter and is never published'));
});

test('a scope belongs to an export, which is not published', () => {
  assert.throws(() => readStarter(starter({ 'manifest.yaml': HEAD + 'scope: organization\n' + CONTENTS })),
    refusalContaining("'scope' belongs to a manifest of kind 'export'"));
});

test('a yank marks the listed catalog version yanked and leaves the others alone', () => {
  const catalog = { catalogVersion: 1, starters: [{ id: 'sail', versions: [{ version: '0.1.13', status: 'published' }, { version: '0.1.14', status: 'published' }] }] };
  applyYanks(catalog, { sail: ['0.1.14'] });
  assert.equal(catalog.starters[0].versions[0].status, 'published');
  assert.equal(catalog.starters[0].versions[1].status, 'yanked');
});

test('a yank naming a version the catalog does not have is refused', () => {
  const catalog = { catalogVersion: 1, starters: [{ id: 'sail', versions: [{ version: '0.1.13', status: 'published' }] }] };
  assert.throws(() => applyYanks(catalog, { sail: ['0.1.99'] }), StarterError);
  assert.throws(() => applyYanks(catalog, { other: ['0.1.13'] }), StarterError);
});
