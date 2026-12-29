import { TestBed } from '@angular/core/testing';
import { MatSnackBar, MatSnackBarRef } from '@angular/material/snack-bar';
import { NavigationStart, Router } from '@angular/router';
import { Subject } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { BannerComponent } from './banner.component';
import { BannerMessage } from './banner-message';
import { BannerService } from './banner.service';

describe('BannerService', () => {
  let service: BannerService;
  let snackBar: { openFromComponent: ReturnType<typeof vi.fn> };
  let routerEvents$: Subject<unknown>;

  function createSnackBarRef() {
    const dismissed$ = new Subject<unknown>();
    const ref = {
      dismiss: vi.fn(() => dismissed$.next({})),
      afterDismissed: vi.fn(() => dismissed$.asObservable()),
    };
    return { ref: ref as unknown as MatSnackBarRef<BannerComponent>, dismissed$ };
  }

  beforeEach(() => {
    routerEvents$ = new Subject<unknown>();
    const first = createSnackBarRef();
    snackBar = { openFromComponent: vi.fn().mockReturnValue(first.ref) };
    TestBed.configureTestingModule({
      providers: [
        { provide: MatSnackBar, useValue: snackBar },
        { provide: Router, useValue: { events: routerEvents$.asObservable() } },
      ],
    });
    service = TestBed.inject(BannerService);
  });

  afterEach(() => {
    routerEvents$.complete();
    TestBed.resetTestingModule();
    vi.clearAllMocks();
  });

  it('is available from root injection', () => {
    expect(service).toBeInstanceOf(BannerService);
  });

  it('opens the banner without a timeout', () => {
    const message: BannerMessage = { key: 'alerts.saved', params: { name: 'Ada' }, scope: 'alerts' };

    service.show(message);

    expect(snackBar.openFromComponent).toHaveBeenCalledWith(BannerComponent, {
      data: message,
      duration: 0,
      horizontalPosition: 'center',
      panelClass: ['banner-snackbar'],
      verticalPosition: 'bottom',
    });
  });

  it('dismisses the active banner before showing its replacement', () => {
    const first = createSnackBarRef();
    const second = createSnackBarRef();
    snackBar.openFromComponent.mockReturnValueOnce(first.ref).mockReturnValueOnce(second.ref);

    service.show({ key: 'first' });
    service.show({ key: 'second' });

    expect(first.ref.dismiss).toHaveBeenCalledOnce();
    expect(second.ref.dismiss).not.toHaveBeenCalled();
    expect(snackBar.openFromComponent).toHaveBeenCalledTimes(2);
  });

  it('dismisses explicitly and safely does nothing when no banner is open', () => {
    const active = createSnackBarRef();
    snackBar.openFromComponent.mockReturnValue(active.ref);

    service.dismiss();
    service.show({ key: 'alerts.saved' });
    service.dismiss();
    service.dismiss();

    expect(active.ref.dismiss).toHaveBeenCalledOnce();
  });

  it('dismisses the active banner when router navigation starts', () => {
    const active = createSnackBarRef();
    snackBar.openFromComponent.mockReturnValue(active.ref);
    service.show({ key: 'alerts.saved' });

    routerEvents$.next(new NavigationStart(1, '/next'));

    expect(active.ref.dismiss).toHaveBeenCalledOnce();
  });

  it('clears the active reference after the banner is dismissed by the user', () => {
    const active = createSnackBarRef();
    snackBar.openFromComponent.mockReturnValue(active.ref);
    service.show({ key: 'alerts.saved' });

    active.dismissed$.next({});
    service.dismiss();

    expect(active.ref.dismiss).not.toHaveBeenCalled();
  });
});