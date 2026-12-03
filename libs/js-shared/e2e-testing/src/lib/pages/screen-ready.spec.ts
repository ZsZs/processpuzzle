import type { Page } from '@playwright/test';
import { describe, expect, it, vi } from 'vitest';
import { waitForStableDetailForm } from './screen-ready';

describe('waitForStableDetailForm', () => {
  it('waits for fields to be populated and the rendered snapshot to stay unchanged', async () => {
    const snapshots: (string | undefined)[] = [undefined, undefined, 'populated', 'populated', 'populated'];
    const activeForm = {
      first: vi.fn(),
      waitFor: vi.fn().mockResolvedValue(undefined),
      evaluate: vi.fn(async () => snapshots.shift()),
    };
    activeForm.first.mockReturnValue(activeForm);
    const page = { locator: vi.fn(() => activeForm) } as unknown as Page;

    await waitForStableDetailForm(page);

    expect(page.locator).toHaveBeenCalledWith('base-form mat-card:not(.base-entity-form-superseded)');
    expect(activeForm.waitFor).toHaveBeenCalledWith({ state: 'visible' });
    expect(activeForm.evaluate).toHaveBeenCalledTimes(5);
  });
});