import type { FoodItem } from '../types';

export function proteinCost(food: FoodItem, price?: number): number | null {
  if (price === undefined || !Number.isFinite(price) || price < 0 || food.protein <= 0 || food.gramsPerUnit <= 0) return null;
  return price / (food.protein * 100 / food.gramsPerUnit);
}
