import type { Page } from '@playwright/test';
import { describe, expect, it, vi } from 'vitest';
import { waitForStableDetailForm } from './screen-ready';

describe('waitForStableDetailForm', () => {
  it('waits for fields to be populated and their state to stay unchanged', async () => {
    const snapshots: (string | undefined)[] = [undefined, undefined, 'populated', 'populated', 'populated'];
    const readout = (snapshot: string | undefined) => ({
      snapshot,
      diagnostics: {
        cardClasses: null,
        formFound: true,
        formClasses: null,
        formChildCount: snapshot === undefined ? 0 : 1,
        formChildren: [],
        controls: [],
      },
    });
    const activeForm = {
      first: vi.fn(),
      waitFor: vi.fn().mockResolvedValue(undefined),
      evaluate: vi.fn(async () => readout(snapshots.shift())),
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
    const form = {
      children: [{ tagName: 'MAT-FORM-FIELD', getAttribute: vi.fn(() => null) }],
      getAttribute: vi.fn(() => null),
      querySelectorAll: vi.fn(() => [control]),
    };
    const card = { querySelector: vi.fn(() => form), getAttribute: vi.fn(() => null) };
    const activeForm = {
      first: vi.fn(),
      waitFor: vi.fn().mockResolvedValue(undefined),
      evaluate: vi.fn(async (evaluate: (element: unknown) => unknown) => {
        const readout = evaluate(card) as { snapshot?: string };
        if (reads++ === 0) value = 'populated';
        return readout;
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
      children: [{ tagName: 'MAT-FORM-FIELD', getAttribute: vi.fn(() => null) }],
      getAttribute: vi.fn(() => null),
      get innerHTML() {
        const marker = presentationMarkerVisible ? ' presentation-ready' : '';
        return `<mat-form-field class="mat-form-field${marker}"></mat-form-field>`;
      },
      querySelectorAll: vi.fn(() => [control]),
    };
    const card = { querySelector: vi.fn(() => form), getAttribute: vi.fn(() => null) };
    const initialMarkup = form.innerHTML;
    const activeForm = {
      first: vi.fn(),
      waitFor: vi.fn().mockResolvedValue(undefined),
      evaluate: vi.fn(async (evaluate: (element: unknown) => unknown) => {
        const readout = evaluate(card) as { snapshot?: string };
        presentationMarkerVisible = !presentationMarkerVisible;
        return readout;
      }),
    };
    activeForm.first.mockReturnValue(activeForm);
    const page = { locator: vi.fn(() => activeForm) } as unknown as Page;

    await waitForStableDetailForm(page);

    expect(form.innerHTML).not.toBe(initialMarkup);
    expect(activeForm.evaluate).toHaveBeenCalledTimes(3);
  });

  it('includes the last observed form state when stabilization times out', async () => {
    const control = {
      tagName: 'INPUT',
      getAttribute: vi.fn((name: string) => ({ type: 'text', name: 'title', formControlName: 'title' })[name as 'type' | 'name' | 'formControlName'] ?? null),
      value: 'still-loading',
      checked: false,
      disabled: false,
    };
    const form = {
      children: [{ tagName: 'MAT-FORM-FIELD', getAttribute: vi.fn(() => 'entity-field') }],
      getAttribute: vi.fn(() => 'ng-invalid'),
      querySelectorAll: vi.fn(() => [control]),
    };
    const card = { querySelector: vi.fn(() => form), getAttribute: vi.fn(() => 'base-entity-form') };
    const activeForm = {
      first: vi.fn(),
      waitFor: vi.fn().mockResolvedValue(undefined),
      evaluate: vi.fn(async (read: (element: unknown) => unknown) => read(card)),
    };
    activeForm.first.mockReturnValue(activeForm);
    const page = { locator: vi.fn(() => activeForm) } as unknown as Page;

    let failure: unknown;
    try {
      await waitForStableDetailForm(page, 1);
    } catch (error) {
      failure = error;
    }

    expect(failure).toBeInstanceOf(Error);
    expect((failure as Error).message).toContain('Last observed detail-form diagnostics');
    expect((failure as Error).message).toContain('still-loading');
    expect((failure as Error).message).toContain('formChildCount');
    expect((failure as Error).message).toContain('stableSamples');
  });
});