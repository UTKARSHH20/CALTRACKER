import { describe, expect, it } from 'vitest';
import indianFoodsJson from '../indianFoods.json';

type Food = { id: string; name: string; kcal: number; gramsPerUnit: number; unitLabel: string; source?: string };

const FOODS = indianFoodsJson as Food[];

describe('the food table', () => {
  it('has no duplicate ids or names', () => {
    expect(new Set(FOODS.map((f) => f.id)).size).toBe(FOODS.length);
    expect(new Set(FOODS.map((f) => f.name.trim().toLowerCase())).size).toBe(FOODS.length);
  });

  it('gives every food a figure and a portion', () => {
    for (const f of FOODS) {
      // A zero-calorie row is only allowed where the name says so, like Diet Coke.
      if (/zero|diet|sugar ?free/i.test(f.name)) {
        expect(f.kcal, f.name).toBeGreaterThanOrEqual(0);
      } else {
        expect(f.kcal, f.name).toBeGreaterThan(0);
      }
      expect(f.gramsPerUnit, f.name).toBeGreaterThan(0);
      expect(f.unitLabel.trim().length, f.name).toBeGreaterThan(0);
    }
  });

  it('carries the imported blocks with their sources', () => {
    const imported = FOODS.filter((f) => (f.source ?? '').length > 10);
    expect(imported.length).toBeGreaterThanOrEqual(4500);
  });

  it('gives every Open Food Facts row its barcode', () => {
    const off = FOODS.filter((f) => f.id.startsWith('off_'));
    expect(off.length).toBeGreaterThanOrEqual(4500);
    for (const f of off) expect(f.source ?? '', f.name).toMatch(/barcode \d+/);
  });
});
