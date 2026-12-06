import { describe, expect, it } from 'vitest';
import { formatClock } from './format-clock';

describe('formatClock', () => {
  it('formats minutes and seconds, hours from an hour on, and a minus sign', () => {
    expect(formatClock(0)).toBe('00:00');
    expect(formatClock(65_900)).toBe('01:05');
    expect(formatClock(3_725_000)).toBe('1:02:05');
    expect(formatClock(-61_000)).toBe('-01:01');
    expect(formatClock(Number.NaN)).toBe('--:--');
  });
});
