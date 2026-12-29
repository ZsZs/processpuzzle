import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MAT_SNACK_BAR_DATA, MatSnackBarRef } from '@angular/material/snack-bar';
import { TranslocoService } from '@jsverse/transloco';
import { BannerMessage } from './banner-message';

@Component({
  selector: 'pp-banner',
  imports: [MatIconButton, MatIcon],
  template: `
    <div class="banner" role="status" aria-live="polite">
      <span class="banner__text">{{ message() }}</span>
      <button mat-icon-button type="button" class="banner__close" [attr.aria-label]="closeLabel()" (click)="dismiss()">
        <mat-icon aria-hidden="true">close</mat-icon>
      </button>
    </div>
  `,
  styles: [
    `
      .banner {
        align-items: center;
        display: flex;
        gap: 12px;
      }

      .banner__text {
        flex: 1 1 auto;
      }

      .banner__close {
        flex: 0 0 auto;
      }
    `,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BannerComponent {
  private readonly data = inject<BannerMessage>(MAT_SNACK_BAR_DATA);
  private readonly transloco = inject(TranslocoService);
  private readonly snackBarRef = inject(MatSnackBarRef<BannerComponent>);

  readonly message = toSignal(
    this.transloco.selectTranslate(this.data.key, this.data.params, this.data.scope ? { scope: this.data.scope } : undefined),
    { initialValue: '' },
  );
  readonly closeLabel = toSignal(this.transloco.selectTranslate('close', undefined, { scope: 'banner' }), { initialValue: '' });

  dismiss(): void {
    this.snackBarRef.dismiss();
  }
}