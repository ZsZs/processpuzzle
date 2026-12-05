import { computed, signal } from '@angular/core';

/** How often, at most, the published {@link ReplayClock.time} signal changes while playing: enough for a scrubber. */
export const CLOCK_PUBLISH_INTERVAL_MS = 100;

/**
 * The one clock a replay runs on.
 *
 * Two readings of the same time: {@link now} is exact and meant for the render loop, which asks every frame;
 * {@link time} is a signal published at most every {@link CLOCK_PUBLISH_INTERVAL_MS} while playing (and at once on
 * every seek, pause or speed change), so the controls follow without re-rendering at the frame rate.
 *
 * Playback stops at the end of the range. Live mode, later, is a range whose end keeps moving.
 */
export class ReplayClock {
  private readonly _playing = signal(false);
  private readonly _speed = signal(1);
  private readonly _time = signal(0);
  private readonly _range = signal({ start: 0, end: 0 });
  private anchorWall = 0;
  private anchorTime = 0;
  private lastPublishWall = Number.NEGATIVE_INFINITY;

  readonly playing = this._playing.asReadonly();
  readonly speed = this._speed.asReadonly();
  readonly time = this._time.asReadonly();
  readonly range = this._range.asReadonly();
  readonly atEnd = computed(() => this._time() >= this._range().end);

  /** @param wallClock the wall time in ms; `performance.now` by default, replaceable in tests. */
  constructor(private readonly wallClock: () => number = () => performance.now()) {}

  /** Sets the range and moves the time to its start, paused. */
  setRange(start: number, end: number): void {
    this._range.set({ start, end: Math.max(start, end) });
    this._playing.set(false);
    this.anchor(start);
  }

  /** The exact current time; also the moment playback is stopped at the end. */
  now(): number {
    if (!this._playing()) return this.anchorTime;
    const t = this.anchorTime + (this.wallClock() - this.anchorWall) * this._speed();
    const { end } = this._range();
    if (t >= end) {
      this._playing.set(false);
      this.anchor(end);
      return end;
    }
    return t;
  }

  /** Called by the render loop each frame: publishes {@link time} when it is due. Returns the exact time. */
  tick(): number {
    const t = this.now();
    const wall = this.wallClock();
    if (this._playing() && wall - this.lastPublishWall >= CLOCK_PUBLISH_INTERVAL_MS) {
      this._time.set(t);
      this.lastPublishWall = wall;
    }
    return t;
  }

  play(): void {
    if (this._playing()) return;
    const { start, end } = this._range();
    // Playing again at the end starts over, as every media player does.
    const from = this.anchorTime >= end ? start : this.anchorTime;
    this.anchor(from);
    this._playing.set(end > start);
  }

  pause(): void {
    if (!this._playing()) return;
    this.anchor(this.now());
    this._playing.set(false);
  }

  toggle(): void {
    if (this._playing()) this.pause();
    else this.play();
  }

  seek(time: number): void {
    const { start, end } = this._range();
    this.anchor(Math.min(end, Math.max(start, time)));
  }

  setSpeed(speed: number): void {
    if (Number.isNaN(speed) || speed <= 0) return;
    this.anchor(this.now());
    this._speed.set(speed);
  }

  private anchor(time: number): void {
    this.anchorTime = time;
    this.anchorWall = this.wallClock();
    this.lastPublishWall = this.anchorWall;
    this._time.set(time);
  }
}
