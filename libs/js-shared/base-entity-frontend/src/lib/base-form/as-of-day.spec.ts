import { FormControl, FormGroup } from '@angular/forms';
import { describe, expect, it } from 'vitest';
import { asOfDay } from './as-of-day';

describe('asOfDay', () => {
  const form = new FormGroup({ invoiceDate: new FormControl('2025-06-01'), note: new FormControl('soon') });

  it('is the ISO date the named attribute holds', () => {
    expect(asOfDay('invoiceDate', form)).toBe('2025-06-01');
  });

  it('is undefined when no attribute is named, the attribute is missing, or it holds no ISO date', () => {
    expect(asOfDay(undefined, form)).toBeUndefined();
    expect(asOfDay('missing', form)).toBeUndefined();
    expect(asOfDay('note', form)).toBeUndefined();
    expect(asOfDay('invoiceDate', undefined)).toBeUndefined();
  });
});
