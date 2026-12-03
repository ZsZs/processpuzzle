import { expect, type Locator, type Page } from '@playwright/test';
import type { BaseEntityDescriptor } from '@processpuzzle/base-entity';
import { buttonTestId, listCancelButtonTestId, listSelectButtonTestId, toTestId } from '../selectors/selector.builder';
import { identificationAttr } from '../data/test-data-factory';
import { entityIdFromDetailUrl, RouteResolver } from '../routing/route.resolver';
import { waitForScreen, waitForStableDetailForm } from './screen-ready';
import { exactText } from '../selectors/text-match';

export class EntityListPO {
  constructor(
    private readonly page: Page,
    private readonly descriptor: BaseEntityDescriptor,
    private readonly routes: RouteResolver,
  ) {}

  // ── Navigation ──────────────────────────────────────────────────

  async navigateTo() {
    await this.page.goto(this.routes.listRoute(this.descriptor));
    await this.page.waitForURL(/\/list$/);
    // Same hazard as the details form's, and the same reason — see {@link waitForScreen}.
    await waitForScreen(this.page, 'base-list');
  }

  async clickNew() {
    const newButton = this.page.getByTestId(buttonTestId(this.descriptor.entityName, 'new'));
    await expect(newButton).toBeEnabled();
    const listUrl = this.page.url();
    // The button being enabled does not mean its handler is wired: Firefox and WebKit regularly deliver the click
    // before Angular has attached it, and nothing happens. The failure then surfaces a whole test timeout later,
    // as a form field that never appears. So the click is only done once the application has actually left the
    // list, and is repeated until it has.
    await expect(async () => {
      if (this.page.url() === listUrl) {
        await newButton.click({ timeout: 2_000 });
      }
      await expect.poll(() => this.page.url(), { timeout: 3_000 }).not.toBe(listUrl);
    }).toPass({ timeout: 20_000 });
    await waitForStableDetailForm(this.page);
  }

  /** Type into the toolbar filter input. */
  async filter(value: string) {
    const input = this.page.getByTestId(`${toTestId(this.descriptor.entityName)}-filter`);
    await input.fill(value);
    await input.dispatchEvent('keyup');
  }

  // ── Locators ────────────────────────────────────────────────────

  rows(): Locator {
    return this.page.locator('tr.mat-mdc-row');
  }

  /** Anchor in the identification column (the only `<a>` Material renders per row). */
  private identificationLink(identificationValue: string): Locator {
    return this.page.locator('tr.mat-mdc-row a').filter({ hasText: exactText(identificationValue) });
  }

  findRowByIdentification(identificationValue: string): Locator {
    return this.rows()
      .filter({ has: this.identificationLink(identificationValue) })
      .first();
  }

  // ── Actions ─────────────────────────────────────────────────────

  /**
   * Click the identification-column link of the row matching the value,
   * wait for the details URL, and return the captured entity id.
   */
  async openDetailsByIdentification(identificationValue: string): Promise<string> {
    await this.filter(identificationValue);
    // The click is repeated until the application has navigated. A click dispatched while the list is still
    // re-rendering after the create reaches no handler, and waiting on the URL alone then times out.
    const link = this.identificationLink(identificationValue).first();
    const listUrl = this.page.url();
    await expect(async () => {
      if (this.page.url() === listUrl) {
        await link.click({ timeout: 2_000 });
      }
      await expect.poll(() => this.page.url(), { timeout: 3_000 }).toMatch(/\/details$/);
    }).toPass({ timeout: 20_000 });
    await waitForStableDetailForm(this.page);
    return entityIdFromDetailUrl(this.page.url());
  }

  /**
   * Toggle the mat-checkbox on the row whose identification cell matches.
   * Select-mode list (entered via SELECT_OR_CREATE) renders the identification
   * column as plain text, not an `<a>`, so we match by cell content.
   */
  async selectRowByIdentification(identificationValue: string) {
    await this.filter(identificationValue);
    const row = this.rows()
      .filter({ has: this.page.locator('td.mat-mdc-cell').filter({ hasText: exactText(identificationValue) }) })
      .first();
    await row.locator('mat-checkbox input[type="checkbox"]').first().check();
  }

  async selectFirstRow() {
    await this.rows().first().locator('mat-checkbox input[type="checkbox"]').first().check();
  }

  /** Click the `{entityName}-select` button (SELECT_OR_CREATE round-trip). */
  async clickSelectButton() {
    await this.page.getByTestId(listSelectButtonTestId(this.descriptor.entityName)).click();
  }

  async deleteByIdentification(identificationValue: string) {
    if (this.descriptor.isAbstract) {
      throw new Error(`[${this.descriptor.entityName}] is abstract; list delete is not applicable`);
    }

    await this.navigateTo();
    await this.selectRowByIdentification(identificationValue);

    const deleteButton = this.page.getByTestId(buttonTestId(this.descriptor.entityName, 'delete'));
    await expect(deleteButton).toBeEnabled();
    await deleteButton.click();
    await this.assertNotInList(identificationValue);
  }

  /** Click the `{entityName}-cancel` button. */
  async clickCancelButton() {
    await this.page.getByTestId(listCancelButtonTestId(this.descriptor.entityName)).click();
  }

  // ── Assertions ──────────────────────────────────────────────────

  async assertNotEmpty() {
    await expect(this.rows().first()).toBeVisible();
  }

  async assertNewButtonVisible() {
    await expect(this.page.getByTestId(buttonTestId(this.descriptor.entityName, 'new'))).toBeVisible();
  }

  async assertNewButtonEnabled() {
    await expect(this.page.getByTestId(buttonTestId(this.descriptor.entityName, 'new'))).toBeEnabled();
  }

  async assertNewButtonDisabled() {
    await expect(this.page.getByTestId(buttonTestId(this.descriptor.entityName, 'new'))).toBeDisabled();
  }

  async assertDeleteButtonDisabled() {
    await expect(this.page.getByTestId(buttonTestId(this.descriptor.entityName, 'delete'))).toBeDisabled();
  }

  async assertFilterVisible() {
    await expect(this.page.getByTestId(`${toTestId(this.descriptor.entityName)}-filter`)).toBeVisible();
  }

  async assertInList(identificationValue: string) {
    if (!identificationAttr(this.descriptor)) return;
    await this.filter(identificationValue);
    await expect(this.identificationLink(identificationValue).first()).toBeVisible();
  }

  async assertNotInList(identificationValue: string) {
    if (!identificationAttr(this.descriptor)) return;
    await this.filter(identificationValue);
    await expect(this.identificationLink(identificationValue)).toHaveCount(0);
  }
}
