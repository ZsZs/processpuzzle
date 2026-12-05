import { beforeEach, describe, expect, it } from 'vitest';
import { CLOCK_PUBLISH_INTERVAL_MS, ReplayClock } from './replay-clock';

describe('ReplayClock', () => {
  let wall: number;
  let clock: ReplayClock;

  beforeEach(() => {
    wall = 1000;
    clock = new ReplayClock(() => wall);
    clock.setRange(10_000, 20_000);
  });

  it('starts paused at the start of the range', () => {
    expect(clock.playing()).toBe(false);
    expect(clock.time()).toBe(10_000);
    expect(clock.now()).toBe(10_000);
    expect(clock.range()).toEqual({ start: 10_000, end: 20_000 });
  });

  it('advances by wall time times speed while playing', () => {
    clock.play();
    wall += 1000;
    expect(clock.now()).toBe(11_000);
    clock.setSpeed(10);
    wall += 500;
    expect(clock.now()).toBe(16_000);
    expect(clock.speed()).toBe(10);
  });

  it('ignores a speed that is not positive', () => {
    clock.setSpeed(0);
    clock.setSpeed(-3);
    expect(clock.speed()).toBe(1);
  });

  it('holds the time on pause and publishes it', () => {
    clock.play();
    wall += 2000;
    clock.pause();
    wall += 5000;
    expect(clock.now()).toBe(12_000);
    expect(clock.time()).toBe(12_000);
    expect(clock.playing()).toBe(false);
    clock.pause();
  });

  it('publishes the time at most every interval while ticking', () => {
    clock.play();
    wall += 10;
    clock.tick();
    expect(clock.time()).toBe(10_000);
    wall += CLOCK_PUBLISH_INTERVAL_MS;
    expect(clock.tick()).toBe(10_000 + 10 + CLOCK_PUBLISH_INTERVAL_MS);
    expect(clock.time()).toBe(10_110);
  });

  it('seeks within the range while playing or paused', () => {
    clock.seek(15_000);
    expect(clock.time()).toBe(15_000);
    clock.seek(99_000);
    expect(clock.now()).toBe(20_000);
    clock.seek(0);
    expect(clock.now()).toBe(10_000);
    clock.play();
    clock.seek(14_000);
    wall += 1000;
    expect(clock.now()).toBe(15_000);
  });

  it('stops at the end and starts over when played again', () => {
    clock.play();
    wall += 99_000;
    expect(clock.now()).toBe(20_000);
    expect(clock.playing()).toBe(false);
    expect(clock.atEnd()).toBe(true);
    clock.play();
    expect(clock.playing()).toBe(true);
    expect(clock.now()).toBe(10_000);
    clock.toggle();
    expect(clock.playing()).toBe(false);
    clock.toggle();
    expect(clock.playing()).toBe(true);
  });

  it('does not play an empty range', () => {
    clock.setRange(5, 5);
    clock.play();
    expect(clock.playing()).toBe(false);
  });
});
