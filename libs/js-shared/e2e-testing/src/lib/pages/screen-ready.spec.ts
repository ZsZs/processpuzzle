import type { Page } from '@playwright/test';
import { describe, expect, it, vi } from 'vitest';
import { waitForStableDetailForm } from './screen-ready';

describe('waitForStableDetailForm', () => {
  it('waits for fields to be populated and their state to stay unchanged', async () => {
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

  it('waits for native control values to stop changing', async () => {
    let value = '';
    let reads = 0;
    const control = {
      tagName: 'INPUT',
      getAttribute: vi.fn(() => 'name'),
      get value() {
        return value;
      },
      checked: false,
      disabled: false,
    };
    const form = { children: [{}], querySelectorAll: vi.fn(() => [control]) };
    const card = { querySelector: vi.fn(() => form) };
    const activeForm = {
      first: vi.fn(),
      waitFor: vi.fn().mockResolvedValue(undefined),
      evaluate: vi.fn(async (evaluate: (element: unknown) => unknown) => {
        const snapshot = evaluate(card);
        if (reads++ === 0) value = 'populated';
        return snapshot;
      }),
    };
    activeForm.first.mockReturnValue(activeForm);
    const page = { locator: vi.fn(() => activeForm) } as unknown as Page;

    await waitForStableDetailForm(page);

    expect(activeForm.evaluate).toHaveBeenCalledTimes(4);
  });

  it('ignores presentation-only markup changes while waiting for the form to settle', async () => {
    let presentationMarkerVisible = false;
    const control = {
      tagName: 'INPUT',
      getAttribute: vi.fn(() => 'documentId'),
      value: 'document-1',
      checked: false,
      disabled: false,
    };
    const form = {
      children: [{}],
      get innerHTML() {
        const marker = presentationMarkerVisible ? ' presentation-ready' : '';
        return `<mat-form-field class="mat-form-field${marker}"></mat-form-field>`;
      },
      querySelectorAll: vi.fn(() => [control]),
    };
    const card = { querySelector: vi.fn(() => form) };
    const initialMarkup = form.innerHTML;
    const activeForm = {
      first: vi.fn(),
      waitFor: vi.fn().mockResolvedValue(undefined),
      evaluate: vi.fn(async (evaluate: (element: unknown) => unknown) => {
        const snapshot = evaluate(card);
        presentationMarkerVisible = !presentationMarkerVisible;
        return snapshot;
      }),
    };
    activeForm.first.mockReturnValue(activeForm);
    const page = { locator: vi.fn(() => activeForm) } as unknown as Page;

    await waitForStableDetailForm(page);

    expect(form.innerHTML).not.toBe(initialMarkup);
    expect(activeForm.evaluate).toHaveBeenCalledTimes(3);
  });
});