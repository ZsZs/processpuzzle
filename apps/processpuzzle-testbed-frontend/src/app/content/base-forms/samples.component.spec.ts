import { beforeEach, describe, expect, it, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
// eslint-disable-next-line @nx/enforce-module-boundaries
import { WorkingContextService } from '@processpuzzle/base-entity';
import { SamplesComponent } from './samples.component';

describe('SamplesComponent', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideTranslocoTesting({ translations: { en: {} } }), provideRouter([{ path: 'samples/:sample', component: SamplesComponent }])],
    });
  });

  const selectedButtonAt = async (sample: string): Promise<string> => {
    const harness = await RouterTestingHarness.create();
    const component = await harness.navigateByUrl(`/samples/${sample}`, SamplesComponent);
    return component.selectedButton();
  };

  it.each([['test-entity'], ['test-entity-component'], ['related-entity'], ['trunk-data'], ['dynamic-entity'], ['demo-root'], ['demo-component-one'], ['demo-component-two'], ['demo-detail']])('highlights the toggle of the sample being shown: %s', async (sample) => {
    expect(await selectedButtonAt(sample)).toBe(sample);
  });

  it('highlights nothing for a sample it does not know', async () => {
    expect(await selectedButtonAt('something-else')).toBe('');
  });
});

describe('SamplesComponent context object banner', () => {
  const bannerOf = async (remembered: string | undefined, entity: Record<string, unknown> | undefined): Promise<string> => {
    const load = vi.fn().mockResolvedValue(entity);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideTranslocoTesting({ translations: { en: {} } }),
        provideRouter([{ path: 'samples/:sample', component: SamplesComponent }]),
        { provide: WorkingContextService, useValue: { current: () => undefined, lastId: () => remembered, load } },
      ],
    });
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/samples/demo-root', SamplesComponent);
    await harness.fixture.whenStable();
    harness.fixture.detectChanges();
    return (harness.routeNativeElement as HTMLElement).querySelector('[data-testid="context-object-banner"]')?.textContent?.trim() ?? '';
  };

  it('names the remembered context object', async () => {
    expect(await bannerOf('r1', { id: 'r1', name: 'Demo Root Alpha' })).toBe('Context object: Demo Root Alpha');
  });

  it('falls back to the id for an object without a name', async () => {
    expect(await bannerOf('r1', { id: 'r1' })).toBe('Context object: r1');
  });

  it('says none is selected when nothing is remembered', async () => {
    expect(await bannerOf(undefined, undefined)).toBe('Context object: none selected');
  });

  it('says none is selected when the remembered object no longer loads', async () => {
    expect(await bannerOf('gone', undefined)).toBe('Context object: none selected');
  });
});

/** What the context row banner's mock remembers: the root's object, and the row picked inside it. */
function rememberedFor(rowKey: string | undefined, name: string, scope: string | undefined): string | undefined {
  if (name === 'demo-root') return 'r1';
  return name === 'demo-component-one' && scope === 'r1' ? rowKey : undefined;
}

describe('SamplesComponent context row banner', () => {
  const bannerOf = async (rowKey: string | undefined): Promise<string> => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideTranslocoTesting({ translations: { en: {} } }),
        provideRouter([{ path: 'samples/:sample', component: SamplesComponent }]),
        {
          provide: WorkingContextService,
          useValue: {
            current: () => undefined,
            lastId: (name: string, scope?: string) => rememberedFor(rowKey, name, scope),
            load: vi.fn(),
          },
        },
      ],
    });
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/samples/demo-detail', SamplesComponent);
    await harness.fixture.whenStable();
    harness.fixture.detectChanges();
    return (harness.routeNativeElement as HTMLElement).querySelector('[data-testid="context-row-banner"]')?.textContent?.trim() ?? '';
  };

  it('names the context row remembered for the context object', async () => {
    expect(await bannerOf('Alpha one A')).toBe('Context row: Alpha one A');
  });

  it('says none is selected without one', async () => {
    expect(await bannerOf(undefined)).toBe('Context row: none selected');
  });
});
