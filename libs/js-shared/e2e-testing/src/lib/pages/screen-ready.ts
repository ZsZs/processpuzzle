import { expect, type Page } from '@playwright/test';

const DETAIL_FORM_STABLE_SAMPLES = 3;
const DETAIL_FORM_STABLE_INTERVAL_MS = 100;
const DETAIL_FORM_DIAGNOSTIC_SAMPLES = 5;

interface DetailFormReadout {
  snapshot?: string;
  diagnostics: {
    cardClasses: string | null;
    formFound: boolean;
    formClasses: string | null;
    formChildCount: number;
    formChildren: { tagName: string; classes: string | null; testId: string | null }[];
    controls: {
      tagName: string;
      type: string | null;
      name: string | null;
      formControlName: string | null;
      value: string;
      checked?: boolean;
      disabled: boolean;
    }[];
  };
}

function readDetailForm(card: Element): DetailFormReadout {
  const form = card.querySelector('form');
  const formChildren = form ? Array.from(form.children) : [];
  const controls = form ? Array.from(form.querySelectorAll('input, textarea, select')) : [];
  const controlDetails = controls.map((control) => {
    const field = control as HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement;
    return {
      tagName: field.tagName,
      type: field.getAttribute('type'),
      name: field.getAttribute('name'),
      formControlName: field.getAttribute('formControlName'),
      value: field.value,
      checked: 'checked' in field ? field.checked : undefined,
      disabled: field.disabled,
    };
  });
  const formChildCount = formChildren.length;
  const snapshot = !form || formChildCount === 0
    ? undefined
    : JSON.stringify({
        formChildCount,
        controls: controlDetails.map(({ tagName, formControlName, value, checked, disabled }) => [tagName, formControlName, value, checked, disabled]),
      });

  return {
    snapshot,
    diagnostics: {
      cardClasses: card.getAttribute('class'),
      formFound: !!form,
      formClasses: form?.getAttribute('class') ?? null,
      formChildCount,
      formChildren: formChildren.map((child) => ({
        tagName: child.tagName,
        classes: child.getAttribute('class'),
        testId: child.getAttribute('data-testid'),
      })),
      controls: controlDetails,
    },
  };
}

/** The host element of a routed base-entity screen: `base-form` for a details form, `base-list` for a list. */
export type ScreenHost = 'base-form' | 'base-list';

/**
 * Waits until the routed screen is in the DOM, which is what makes {@link Page.url} worth reading.
 *
 * `page.goto` resolves on the browser's `load` event — before Angular has bootstrapped, let alone routed.
 * An application whose `UrlSerializer` decorates the URL rewrites the address bar a moment after that:
 * `provideLocaleRouting` in `@processpuzzle/util` prefixes the active language, turning `/…/list` into
 * `/en/…/list`. Measured against the testbed dev server, `goto` resolved at 3116 ms, the rewrite landed at
 * 3937 ms, and the screen attached at 4326 ms — so a URL read straight after `goto` is one the application
 * is about to abandon, and the screen attaching is reliably after the rewrite.
 *
 * That gap matters because the URLs read here are not merely asserted on, they are *anchors*: an embedded
 * child's expected route is built by appending to its owner's URL, and a form's return target is the URL
 * captured before drilling into it. Anchored on the pre-rewrite URL, both then wait for an address the
 * application will never show again — which costs a whole test timeout each rather than failing fast, and
 * is what took out every EMBEDDED_COMPONENTS case when locale routing was introduced.
 *
 * Waiting on the screen rather than on the prefix keeps this ignorant of locales, which is the point: in an
 * application whose serializer adds nothing the URL never changes, and this just returns once the screen is
 * up. Nothing here has to know which serializer is installed.
 */
export async function waitForScreen(page: Page, host: ScreenHost): Promise<void> {
  await page.locator(host).first().waitFor({ state: 'attached' });
}

/**
 * Waits until the active detail form's dynamic fields are mounted and their values settle.
 * The form host and its action buttons can exist before the entity data has populated those fields.
 */
export async function waitForStableDetailForm(page: Page, timeoutMs = 15_000): Promise<void> {
  const activeForm = page.locator('base-form mat-card:not(.base-entity-form-superseded)').first();
  await activeForm.waitFor({ state: 'visible' });

  let previousSnapshot: string | undefined;
  let stableSamples = 0;
  let lastReadout: DetailFormReadout | undefined;
  const recentSnapshots: { snapshot: string | null; stableSamples: number }[] = [];
  try {
    await expect
      .poll(
        async () => {
          const readout = await activeForm.evaluate(readDetailForm);
          lastReadout = readout;
          const snapshot = readout.snapshot;

          if (snapshot === undefined) {
            previousSnapshot = undefined;
            stableSamples = 0;
          } else {
            stableSamples = snapshot === previousSnapshot ? stableSamples + 1 : 1;
            previousSnapshot = snapshot;
          }

          recentSnapshots.push({ snapshot: snapshot ?? null, stableSamples });
          if (recentSnapshots.length > DETAIL_FORM_DIAGNOSTIC_SAMPLES) recentSnapshots.shift();

          return stableSamples >= DETAIL_FORM_STABLE_SAMPLES;
        },
        { intervals: [DETAIL_FORM_STABLE_INTERVAL_MS], timeout: timeoutMs },
      )
      .toBe(true);
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    const diagnostics = JSON.stringify(
      {
        requiredStableSamples: DETAIL_FORM_STABLE_SAMPLES,
        stableSamples,
        recentSnapshots,
        lastObservedForm: lastReadout?.diagnostics ?? null,
      },
      null,
      2,
    );
    throw new Error(`${message}\nLast observed detail-form diagnostics:\n${diagnostics}`, { cause: error });
  }
}
