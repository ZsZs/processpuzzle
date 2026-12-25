/** One position the device reported: the fields the browser's Geolocation API gives, in its own units (speed in m/s). */
export interface TrackFix {
  readonly capturedAt: string;
  readonly latitude: number;
  readonly longitude: number;
  readonly accuracy?: number;
  readonly speed?: number;
  readonly heading?: number;
}

/**
 * The fixes a tracking control holds on the device until they reach the server. Sent in batches, oldest first. A
 * batch that failed to send goes back to the front, so nothing is lost or reordered; past `maxPending` the oldest
 * fixes are dropped, so a device offline for hours cannot grow without limit.
 */
export class TrackPositionBuffer {
  private fixes: TrackFix[] = [];

  constructor(
    readonly batchSize = 50,
    readonly maxPending = 2000,
  ) {}

  get size(): number {
    return this.fixes.length;
  }

  push(fix: TrackFix): void {
    this.fixes.push(fix);
    this.trim();
  }

  take(): TrackFix[] {
    return this.fixes.splice(0, this.batchSize);
  }

  requeue(batch: readonly TrackFix[]): void {
    this.fixes = [...batch, ...this.fixes];
    this.trim();
  }

  private trim(): void {
    if (this.fixes.length > this.maxPending) this.fixes.splice(0, this.fixes.length - this.maxPending);
  }
}
