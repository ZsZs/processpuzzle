import type { FormGroup } from '@angular/forms';

/**
 * The day a picked record must be valid on, for a reference to a type with validity: the value of the record's attribute
 * the reference names, when that value is an ISO date. Undefined otherwise, so the server reads today.
 */
export function asOfDay(attributeName: string | undefined, formGroup: FormGroup | undefined): string | undefined {
  if (!attributeName) return undefined;
  const value: unknown = formGroup?.get(attributeName)?.value;
  return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value) ? value : undefined;
}
