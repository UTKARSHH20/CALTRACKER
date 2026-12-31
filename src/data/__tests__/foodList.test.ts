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
      expect(f.kcal, f.name).toBeGreaterThan(0);
      expect(f.gramsPerUnit, f.name).toBeGreaterThan(0);
      expect(f.unitLabel.trim().length, f.name).toBeGreaterThan(0);
    }
  });

  it('carries the imported USDA block with its source', () => {
    const imported = FOODS.filter((f) => (f.source ?? '').length > 10);
    expect(imported.length).toBeGreaterThanOrEqual(70);
  });
});
