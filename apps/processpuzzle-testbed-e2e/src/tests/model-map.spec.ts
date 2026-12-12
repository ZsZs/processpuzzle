import { expect, Page, test } from '@playwright/test';

const MODEL_MAP = '/en/design/model-map';

/** The map is drawn once every contributor has answered: generous, because a loaded stack takes a while. */
const MAP_TIMEOUT = 30_000;

/**
 * The model map: a read-only dependency graph of entities, rules, states, events, workflows, documents and
 * widgets. These specs cover what the unit tests cannot: that the real contributors produce a graph from the seeded
 * metadata, and that the kind filter, focus and the saved layout work in the browser.
 */
test.describe('Model map @auth', () => {
  test.setTimeout(90_000);

  const nodes = (page: Page) => page.locator('[data-testid^="model-map-node-"]');
  const nodesOfKind = (page: Page, kind: string) => page.locator(`[data-testid^="model-map-node-${kind}:"]`);

  const openMap = async (page: Page) => {
    await page.goto(MODEL_MAP);
    await expect(nodes(page).first()).toBeVisible({ timeout: MAP_TIMEOUT });
  };

  test('draws the seeded model and says nothing is selected', async ({ page }) => {
    await openMap(page);
    await expect(nodesOfKind(page, 'entity').first()).toBeVisible();
    await expect(nodesOfKind(page, 'workflow').first()).toBeVisible();
    await expect(page.getByTestId('model-map-nothing-selected')).toBeVisible();
  });

  test('clicking an element shows it in the property panel', async ({ page }) => {
    await openMap(page);
    await nodesOfKind(page, 'entity').first().click();
    await expect(page.getByTestId('model-map-selected')).toBeVisible();
    await expect(page.getByTestId('model-map-nothing-selected')).toBeHidden();
  });

  test('unticking a kind hides its elements, ticking it brings them back', async ({ page }) => {
    await openMap(page);
    const before = await nodesOfKind(page, 'workflow').count();
    expect(before).toBeGreaterThan(0);

    await page.getByTestId('modeler-kind-workflow').locator('input').uncheck();
    await expect(nodesOfKind(page, 'workflow')).toHaveCount(0);
    await expect(nodesOfKind(page, 'entity').first()).toBeVisible();

    await page.getByTestId('modeler-kind-workflow').locator('input').check();
    await expect(nodesOfKind(page, 'workflow')).toHaveCount(before);
  });

  test('focusing an element narrows the map to its neighbourhood, and show-all restores it', async ({ page }) => {
    await openMap(page);
    const all = await nodes(page).count();

    await nodesOfKind(page, 'entity').first().click();
    await page.getByTestId('model-map-focus').click();
    await expect(page.getByTestId('modeler-focus')).toBeVisible();
    await expect.poll(() => nodes(page).count()).toBeLessThan(all);

    await page.getByTestId('modeler-focus-clear').click();
    await expect(nodes(page)).toHaveCount(all);
  });

  test('the layout can be saved and reset', async ({ page }) => {
    await openMap(page);
    await page.getByTestId('model-map-save').click();
    await expect(page.getByTestId('model-map-status')).toBeVisible();
    await expect(page.getByTestId('model-map-status')).not.toContainText(/not saved/i);

    await page.getByTestId('model-map-reset').click();
    await expect(nodes(page).first()).toBeVisible();
  });
});
