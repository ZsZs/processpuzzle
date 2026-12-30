import { inject, Injectable } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationStart, Router } from '@angular/router';
import { MatSnackBar, MatSnackBarRef } from '@angular/material/snack-bar';
import { filter } from 'rxjs';
import { BannerComponent } from './banner.component';
import { BannerMessage } from './banner-message';

@Injectable({ providedIn: 'root' })
export class BannerService {
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);
  private activeBanner: MatSnackBarRef<BannerComponent> | undefined;

  constructor() {
    this.router.events
      .pipe(
        filter((event): event is NavigationStart => event instanceof NavigationStart),
        takeUntilDestroyed(),
      )
      .subscribe(() => this.dismiss());
  }

  show(message: BannerMessage): void {
    this.dismiss();
    const ref = this.snackBar.openFromComponent<BannerComponent, BannerMessage>(BannerComponent, {
      data: message,
      duration: 0,
      horizontalPosition: 'center',
      panelClass: ['banner-snackbar'],
      verticalPosition: 'bottom',
    });
    this.activeBanner = ref;
    ref.afterDismissed().subscribe(() => {
      if (this.activeBanner === ref) this.activeBanner = undefined;
    });
  }

  dismiss(): void {
    const activeBanner = this.activeBanner;
    if (!activeBanner) return;
    this.activeBanner = undefined;
    activeBanner.dismiss();
  }
}