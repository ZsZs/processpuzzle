import { describe, expect, it } from 'vitest';
import { kindColor, kindDesignerSection, MODEL_MAP_KINDS } from './model-map-kinds';

describe('model map kinds', () => {
  it('gives every presented kind its own colour and a designer section', () => {
    expect(new Set(MODEL_MAP_KINDS.map(kindColor)).size).toBe(MODEL_MAP_KINDS.length);
    expect(MODEL_MAP_KINDS.every((kind) => kindDesignerSection(kind) !== undefined)).toBe(true);
  });

  it('falls back to a neutral colour and no section for a kind nobody declared', () => {
    expect(kindColor('mystery')).toBe('#757575');
    expect(kindDesignerSection('mystery')).toBeUndefined();
  });
});
