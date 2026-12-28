import { describe, expect, it } from 'vitest';
import { proteinCost } from '../mess';
import type { FoodItem } from '../../types';

const food: FoodItem = {
  id: 'test', name: 'Test', category: 'staples_protein',
  unitLabel: '1 scoop (25g)', gramsPerUnit: 25,
  kcal: 100, protein: 20, carbs: 2, fat: 1
};

describe('protein cost', () => {
  it('compares prices per 100g against protein per 100g', () => {
    expect(proteinCost(food, 160)).toBe(2);
  });
  it('leaves unpriced and protein-free foods unranked', () => {
    expect(proteinCost(food)).toBeNull();
    expect(proteinCost({ ...food, protein: 0 }, 10)).toBeNull();
    expect(proteinCost(food, -1)).toBeNull();
    expect(proteinCost(food, NaN)).toBeNull();
  });
});
