import { expect, test, type Page } from '@playwright/test';

/**
 * The context object of the Base Entity samples: "Demo Root" is the aggregate root, "Demo Component One" a kind of
 * part it embeds. A context object is chosen only inside a routing request: a URL that names one as `unknown` (or a
 * part radio, which builds such a URL) sends the user to the list that offers it. The ways a user meets it are tested
 * here; what the entity forms do once opened is the CRUD suites' business and is deliberately not repeated.
 *
 * Each test is its own browser context, so the remembered context object (localStorage) starts empty — "the page is
 * refreshed" is a fresh `goto`. The seeded roots are create-only, so these tests read them and change nothing.
 */
const ROOT_LIST_PATH = '/base-entity/samples/demo-root/list';
const DETAIL_REQUEST_PATH = '/base-entity/samples/demo-root/unknown/demo-component-one/unknown/demo-detail/list';
const ALPHA = 'Demo Root Alpha';
const BETA = 'Demo Root Beta';
const PART_LIST = /\/demo-root\/([^/]+)\/demo-component-one\/list$/;

test.describe('[ContextObject] SCENARIOS', () => {
  test('1. the root list offers no context object choice outside a routing request', async ({ page }) => {
    await openRootList(page);
    await expect(page.getByTestId('demoRoot-set-active-context')).toHaveCount(0);

    await tick(page, ALPHA);
    await expect(page.getByTestId('demoRoot-set-active-context')).toHaveCount(0);
    await expect(page).toHaveURL(/\/demo-root\/list$/);
  });

  test('2. opening a part list without a context object asks for one, then continues to the list', async ({ page }) => {
    await openRootList(page);

    await page.getByRole('radio', { name: 'Embedded Component One' }).click();

    // Sent to the aggregate's list, which says where the user was heading.
    await expect(page).toHaveURL(/\/demo-root\/list$/);
    await expect(page.getByTestId('context-object-hint')).toBeVisible();
    await expect(page.getByTestId('demoRoot-set-active-context')).toBeDisabled();

    await tick(page, BETA);
    await page.getByTestId('demoRoot-set-active-context').click();

    await expect(page).toHaveURL(PART_LIST);
    await expect(rowOf(page, 'Beta one A')).toBeVisible();
    await expect(rowOf(page, 'Alpha one A')).toHaveCount(0);
    await expect(page.getByTestId('context-object-banner')).toContainText(BETA);
  });

  test('3. editing the aggregate root opens its details, by the Edit button and by its name link', async ({ page }) => {
    await openRootList(page);
    await expect(page.getByTestId('demoRoot-edit')).toBeDisabled();

    await tick(page, ALPHA);
    await expect(page.getByTestId('demoRoot-edit')).toBeEnabled();
    await page.getByTestId('demoRoot-edit').click();
    await expect(page).toHaveURL(/\/demo-root\/[^/]+\/details$/);

    // The name link is a way in of its own: it must not select the row it sits on.
    await openRootList(page);
    await rowOf(page, BETA).locator('a.link-to-details').click();
    await expect(page).toHaveURL(/\/demo-root\/[^/]+\/details$/);
    await page.goBack();
    await expect(rowOf(page, BETA).getByRole('checkbox')).not.toBeChecked();
  });

  test('4. forgets a context object that no longer exists', async ({ page }) => {
    const staleId = '00000000-0000-4000-8000-000000000001';
    const staleLookup = `/organizations/processpuzzle-testbed/entities/demo-root/${staleId}`;
    let staleLookups = 0;
    page.on('response', (response) => {
      if (response.url().endsWith(staleLookup)) staleLookups++;
    });
    const staleResponse = page.waitForResponse((response) => response.url().endsWith(staleLookup));
    await page.addInitScript((id) => {
      if (sessionStorage.getItem('stale-context-seeded')) return;
      localStorage.setItem('pp.workingContext.demo-root.last', id);
      sessionStorage.setItem('stale-context-seeded', 'true');
    }, staleId);

    await openRootList(page);
    expect((await staleResponse).status()).toBe(404);
    await expect(page.getByTestId('context-object-banner')).toContainText('none selected');
    await expect.poll(() => page.evaluate(() => localStorage.getItem('pp.workingContext.demo-root.last'))).toBeNull();
    await expect(page.locator('simple-snack-bar, .mat-mdc-snack-bar-label')).toHaveCount(0);

    await page.reload();
    await expect(rowOf(page, ALPHA)).toBeVisible({ timeout: 30_000 });
    expect(staleLookups).toBe(1);

    // Chosen again inside a routing request: a part radio asks for the object.
    await page.getByRole('radio', { name: 'Embedded Component One' }).click();
    await tick(page, ALPHA);
    await page.getByTestId('demoRoot-set-active-context').click();
    await expect(page).toHaveURL(PART_LIST);
    await expect(page.getByTestId('context-object-banner')).toContainText(ALPHA);
  });

  test('5. a part picked as the context row narrows the details below it', async ({ page }) => {
    // Typed as a routing request: the root is chosen first, then the part row, which ends the request on the detail list.
    await page.goto(DETAIL_REQUEST_PATH);
    await expect(rowOf(page, ALPHA)).toBeVisible({ timeout: 30_000 });
    await tick(page, ALPHA);
    await page.getByTestId('demoRoot-set-active-context').click();

    await expect(page).toHaveURL(PART_LIST);
    await tick(page, 'Alpha one A');
    await page.getByTestId('demoComponentOne-set-active-context').click();

    await expect(page).toHaveURL(/\/demo-root\/[^/]+\/demo-component-one\/Alpha%20one%20A\/demo-detail\/list$/);
    await expect(rowOf(page, 'Alpha detail 1')).toBeVisible();
    await expect(rowOf(page, 'Alpha detail 2')).toBeVisible();
    await expect(rowOf(page, 'Alpha detail 3')).toHaveCount(0);
    await expect(rowOf(page, 'Beta detail 1')).toHaveCount(0);
  });
});

async function openRootList(page: Page): Promise<void> {
  await page.goto(ROOT_LIST_PATH);
  // The list loads its rows from the backend after a lazy chunk and the metadata definition: slower than the default budget on a cold stack.
  await expect(rowOf(page, ALPHA)).toBeVisible({ timeout: 30_000 });
}

/** A row of the list on screen, found by the text it shows. */
function rowOf(page: Page, text: string) {
  return page.locator('tr.mat-mdc-row').filter({ hasText: text });
}

/** Selects the row with its checkbox — the only thing that selects. */
async function tick(page: Page, text: string): Promise<void> {
  await rowOf(page, text).getByRole('checkbox').check();
}
