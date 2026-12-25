import { Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { MatSlideToggle } from '@angular/material/slide-toggle';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { BaseEntity, PersistedEntity } from '../../base-entity/base-entity';
import { EntityLabelPipe } from '../../i18n/entity-label.pipe';
import { BaseFormControlComponent } from '../base-form-control.component';
import { TrackFix, TrackPositionBuffer } from './track-position-buffer';
import { TRACK_FIX_SOURCE, TRACK_POINT_SINK } from './track-point-sink';

/** How often the device sends what it holds, when a full batch has not gathered sooner. */
const FLUSH_INTERVAL_MS = 10_000;

/**
 * A `TRACKING` attribute: a switch that starts and stops the device's position capture for this record.
 *
 * The positions are not shown; the control shows that tracking is on, how many positions reached the server and when
 * the last one was read. While on, fixes are held in a {@link TrackPositionBuffer} and sent in batches through the
 * application's {@link TRACK_POINT_SINK}, every few seconds or as soon as a batch is full. Switching off sends what is
 * still held. The switch needs a saved record (the positions belong to it) and a browser that can read the position.
 */
@Component({
  selector: 'base-tracking',
  standalone: true,
  imports: [MatSlideToggle, EntityLabelPipe, TranslocoPipe],
  template: `
    <div class="pp-tracking" [id]="config().attrName">
      <div class="pp-tracking__line">
        <span class="pp-tracking__title">{{ config().i18nKey() | ppLabel: config().label }}</span>
        <mat-slide-toggle data-testid="tracking-switch" [checked]="on()" [disabled]="!canSwitch()" (change)="toggle($event.checked)">
          {{ 'base_entity.tracking.switch' | transloco }}
        </mat-slide-toggle>
      </div>
      <p class="pp-tracking__status" data-testid="tracking-status">{{ status() }}</p>
    </div>
  `,
  styles: [
    `
      .pp-tracking {
        display: flex;
        flex-direction: column;
        gap: 4px;
        margin: 8px 0;
      }
      .pp-tracking__line {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
      }
      .pp-tracking__title {
        font-weight: 500;
      }
      .pp-tracking__status {
        margin: 0;
        font-size: 0.875rem;
        opacity: 0.8;
      }
    `,
  ],
})
export class TrackingComponent<Entity extends BaseEntity> extends BaseFormControlComponent<Entity> implements OnInit {
  readonly on = signal(false);
  readonly sent = signal(0);
  readonly pending = signal(0);
  readonly lastFix = signal<string | undefined>(undefined);
  readonly failed = signal(false);

  private readonly fixSource = inject(TRACK_FIX_SOURCE);
  private readonly sink = inject(TRACK_POINT_SINK, { optional: true });
  private readonly transloco = inject(TranslocoService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly buffer = new TrackPositionBuffer();
  private stopWatching?: () => void;
  private timer?: ReturnType<typeof setInterval>;
  private flushing = false;
  /** The stored record, once it exists: the switch creates it the first time it is turned on. */
  private record?: PersistedEntity<Entity>;

  /** No sink, or no position to read: the switch cannot be turned on here. */
  readonly unsupported = computed(() => !this.fixSource.isAvailable() || !this.sink);

  readonly status = computed(() => {
    if (this.unsupported()) return this.t('unsupported');
    if (!this.on()) return this.t('off');
    if (this.failed()) return this.t('pending', { count: this.pending() });
    const lastFix = this.lastFix();
    if (!lastFix) return this.t('waiting');
    return this.t('on', { sent: this.sent(), time: new Date(lastFix).toLocaleTimeString() });
  });

  // region Angular lifecycle hooks
  ngOnInit(): void {
    this.destroyRef.onDestroy(() => void this.stop(true));
    const entity = this.entity();
    if (entity?.id) this.record = entity as PersistedEntity<Entity>;
    if (this.value() === true && this.recordId()) this.start();
    this.on.set(this.value() === true && !this.unsupported() && !!this.recordId());
  }

  // endregion

  // region event handling methods
  canSwitch(): boolean {
    return !this.config().disabled && this.control()?.enabled !== false && !this.unsupported();
  }

  /**
   * Switching on creates the record, or updates it, with the switch on; switching off sends what is still held and
   * stores the switch off. The switch is saved on its own, so the form is left pristine and offers no Save for it.
   */
  async toggle(checked: boolean): Promise<void> {
    if (checked) {
      const created = !this.recordId();
      if (!(await this.persist(true))) {
        this.setSwitch(false);
        return;
      }
      this.setSwitch(true);
      const id = this.recordId();
      if (created && id) {
        // This form would create the record again on Save. The saved record's form resumes tracking from its stored switch.
        await this.formNavigator.navigateToDetails(this.entityName(), id);
        return;
      }
      this.start();
      return;
    }
    await this.stop(true);
    if (!(await this.persist(false))) this.failed.set(true);
    this.setSwitch(false);
  }

  // endregion

  // region private helper methods
  private recordId(): string | undefined {
    return this.record?.id;
  }

  private control() {
    return this.formGroup?.get(this.config().attrName) ?? null;
  }

  /** Stores the record with the switch in its new position; resolves `false` when the server did not take it. */
  private async persist(tracking: boolean): Promise<boolean> {
    const values = { ...this.entity(), ...this.record, ...this.formGroup?.getRawValue(), tracking };
    try {
      const stored = this.record
        ? await this.store.update(values as PersistedEntity<Entity>)
        : await this.store.add(values as Entity);
      if (stored) this.record = stored;
      return !!stored;
    } catch {
      return false;
    }
  }

  private setSwitch(checked: boolean): void {
    const control = this.control();
    control?.setValue(checked, { emitEvent: false });
    control?.markAsPristine();
  }
  private start(): void {
    if (this.stopWatching) return;
    this.on.set(true);
    this.stopWatching = this.fixSource.watch(
      (fix) => this.receive(fix),
      () => this.failed.set(true),
    );
    this.timer = setInterval(() => void this.flush(), FLUSH_INTERVAL_MS);
  }

  private receive(fix: TrackFix): void {
    this.buffer.push(fix);
    this.lastFix.set(fix.capturedAt);
    this.pending.set(this.buffer.size);
    if (this.buffer.size >= this.buffer.batchSize) void this.flush();
  }

  private async stop(drain: boolean): Promise<void> {
    this.stopWatching?.();
    this.stopWatching = undefined;
    if (this.timer !== undefined) clearInterval(this.timer);
    this.timer = undefined;
    this.on.set(false);
    if (drain) {
      let sent = true;
      while (this.buffer.size > 0 && sent) sent = await this.flush();
    }
  }

  /** Sends one batch; a failed batch goes back into the buffer. Resolves `true` when a batch reached the server. */
  private async flush(): Promise<boolean> {
    const recordId = this.recordId();
    if (this.flushing || !this.sink || !recordId || this.buffer.size === 0) return false;
    this.flushing = true;
    const batch = this.buffer.take();
    try {
      await this.sink.send(recordId, batch);
      this.sent.update((count) => count + batch.length);
      this.failed.set(false);
      return true;
    } catch {
      this.buffer.requeue(batch);
      this.failed.set(true);
      return false;
    } finally {
      this.flushing = false;
      this.pending.set(this.buffer.size);
    }
  }

  private t(key: string, params: Record<string, unknown> = {}): string {
    return this.transloco.translate(`base_entity.tracking.${key}`, params);
  }

  // endregion
}
