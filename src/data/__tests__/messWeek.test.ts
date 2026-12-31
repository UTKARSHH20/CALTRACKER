import { describe, expect, it } from 'vitest';
import { foodIdsForDishes, messDayKcal, messDishesFor } from '../messWeek';
import indianFoodsJson from '../indianFoods.json';

describe('the shared mess week', () => {
  it('has all seven days', () => {
    for (let day = 0; day < 7; day++) {
      expect(messDishesFor(day).length).toBeGreaterThan(0);
    }
  });

  it('counts a day the same way the app does: one staple, not both', () => {
    // The number the Android Mess screen renders for Wednesday.
    expect(messDayKcal(2)).toBe(2748);
  });

  it('carries the dishes a meal is served with', () => {
    const wednesday = messDishesFor(2).map((d) => d.name);
    expect(wednesday).toContain('Rice');
    expect(wednesday).not.toContain('Roti');
  });
});

describe('loading the shared week into a blank mess menu', () => {
  it('matches dishes by name and by alias, and reports what it cannot match', () => {
    const foods = [
      { id: 'f1', name: 'Idli (Steamed)', aliases: ['idly'] },
      { id: 'f2', name: 'Sambar', aliases: ['sambhar'] },
      { id: 'f3', name: 'Curd Rice (Thayir Sadam)', aliases: [] }
    ];
    const out = foodIdsForDishes(
      [
        { name: 'Idli (Steamed)', kcal: 78, protein: 2.4, carbs: 16, fat: 0.4, unit: '1 idli' },
        { name: 'sambhar', kcal: 96, protein: 6, carbs: 14, fat: 4, unit: '1 katori' },
        { name: 'Mystery Kheer', kcal: 200, protein: 4, carbs: 30, fat: 6, unit: '1 katori' }
      ],
      foods
    );
    expect(out.ids).toEqual(['f1', 'f2']);
    expect(out.unmatched).toEqual(['Mystery Kheer']);
  });

  it('gives every weekday a menu a first-time visitor can load', () => {
    const foods = indianFoodsJson as Array<{ id: string; name: string; aliases?: string[] }>;
    for (let day = 0; day < 7; day++) {
      const { ids } = foodIdsForDishes(messDishesFor(day), foods);
      expect(ids.length, `day ${day}`).toBeGreaterThan(0);
    }
  });
});
