import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_SNACK_BAR_DATA, MatSnackBarRef } from '@angular/material/snack-bar';
import { TranslocoService, TranslocoTestingModule } from '@jsverse/transloco';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { BannerComponent } from './banner.component';

describe('BannerComponent', () => {
  let fixture: ComponentFixture<BannerComponent>;
  let transloco: TranslocoService;
  let snackBarRef: { dismiss: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    snackBarRef = { dismiss: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [
        BannerComponent,
        TranslocoTestingModule.forRoot({
          langs: {
            en: {},
            de: {},
            'alerts/en': { greeting: 'Hello {{name}}' },
            'alerts/de': { greeting: 'Hallo {{name}}' },
            'banner/en': { close: 'Close' },
            'banner/de': { close: 'Schließen' },
          },
          translocoConfig: { availableLangs: ['en', 'de'], defaultLang: 'en', reRenderOnLangChange: true },
          preloadLangs: true,
        }),
      ],
      providers: [
        { provide: MAT_SNACK_BAR_DATA, useValue: { key: 'greeting', params: { name: 'Ada' }, scope: 'alerts' } },
        { provide: MatSnackBarRef, useValue: snackBarRef },
      ],
    }).compileComponents();

    transloco = TestBed.inject(TranslocoService);
    fixture = TestBed.createComponent(BannerComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  });

  afterEach(() => TestBed.resetTestingModule());

  it('renders the caller translation with interpolation and the localized close label', () => {
    expect(fixture.nativeElement.querySelector('.banner__text').textContent.trim()).toBe('Hello Ada');
    expect(fixture.nativeElement.querySelector('button').getAttribute('aria-label')).toBe('Close');
  });

  it('updates the caller message and close label when the active language changes', async () => {
    transloco.setActiveLang('de');
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.banner__text').textContent.trim()).toBe('Hallo Ada');
    expect(fixture.nativeElement.querySelector('button').getAttribute('aria-label')).toBe('Schließen');
  });

  it('dismisses the banner when the user closes it', () => {
    fixture.nativeElement.querySelector('button').click();

    expect(snackBarRef.dismiss).toHaveBeenCalledOnce();
  });
});