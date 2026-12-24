import { describe, expect, it } from 'vitest';
import { CatalogStarter, compareStarterVersions, InstalledStarter, nextUpgradeVersion } from './starter';

describe('compareStarterVersions', () => {
  it('orders dotted versions numerically and treats missing parts as zero', () => {
    expect(compareStarterVersions('0.1.10', '0.1.2')).toBeGreaterThan(0);
    expect(compareStarterVersions('1.2', '1.2.0')).toBe(0);
    expect(compareStarterVersions('1.2.0', '1.2')).toBe(0);
  });

  it('orders pre-releases before releases and compares qualifiers lexically', () => {
    expect(compareStarterVersions('1.2.0-rc1', '1.2.0')).toBeLessThan(0);
    expect(compareStarterVersions('1.2.0', '1.2.0-rc1')).toBeGreaterThan(0);
    expect(compareStarterVersions('1.2.0-alpha', '1.2.0-beta')).toBeLessThan(0);
    expect(compareStarterVersions('1.2.0-beta', '1.2.0-alpha')).toBeGreaterThan(0);
    expect(compareStarterVersions('1.2.0-rc1', '1.2.0-rc1')).toBe(0);
  });
});

describe('nextUpgradeVersion', () => {
  const installed: InstalledStarter = {
    starterId: 'inventory',
    version: '0.1.55',
    installedAt: '2026-10-05T10:00:00Z',
    offeredVersion: '0.1.62',
    upgradeAvailable: true,
  };

  const catalog: CatalogStarter[] = [
    {
      id: 'inventory',
      name: 'Inventory',
      versions: ['0.1.56', '0.1.58', '0.1.62'].map((version) => ({ version, status: 'published' })),
    },
  ];

  it('returns no target when no upgrade is available or no version is offered', () => {
    expect(nextUpgradeVersion({ ...installed, upgradeAvailable: false }, catalog)).toBeUndefined();
    expect(nextUpgradeVersion({ ...installed, offeredVersion: undefined }, catalog)).toBeUndefined();
  });

  it('returns no target when the starter is absent from the catalog or has no eligible version', () => {
    expect(nextUpgradeVersion(installed, [])).toBeUndefined();
    expect(
      nextUpgradeVersion(installed, [
        { ...catalog[0], versions: [{ version: '0.1.55', status: 'published' }, { version: '0.1.63', status: 'published' }] },
      ]),
    ).toBeUndefined();
  });

  it('selects the earliest eligible version even when later versions appear first', () => {
    expect(nextUpgradeVersion(installed, catalog)).toBe('0.1.56');
  });
});