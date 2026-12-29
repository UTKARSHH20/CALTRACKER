import { describe, expect, it } from 'vitest';
import { PREP_SCALING, prepFactors, scaleMacros } from '../search';
import type { FoodItem, PrepStyle } from '../../types';
import fixture from '../../../shared/prep-scaling-parity.json';

/**
 * The prep-scaling bug this guards: the phone used to scale a home or restaurant dish as
 * -15 / +45 kcal per unit and 0.85 / 1.35 on fat, while the web used 0.85 / 1.25 on kcal and
 * 0.65 / 1.45 on fat. The same masala dosa logged at home was 295 kcal on the phone and 264 kcal
 * on the web.
 *
 * The cases below come from `shared/prep-scaling-parity.json`, which the Android unit test reads
 * too, so both platforms are pinned to one table of numbers instead of each asserting its own.
 */
describe('prep scaling parity with Android', () => {
  const cases = fixture.cases as Array<{
    label: string;
    food: FoodItem;
    quantity: number;
    prepStyle: string;
    expected: { kcal: number; protein: number; carbs: number; fat: number; fiber: number };
  }>;

  it('uses the same prep factors the Android engine is pinned to', () => {
    expect(PREP_SCALING).toEqual(fixture.factors);
  });

  it('scales every shared fixture case to the shared numbers', () => {
    for (const c of cases) {
      const got = scaleMacros(c.food, c.quantity, c.prepStyle as PrepStyle);
      expect({ label: c.label, ...got }).toEqual({ label: c.label, ...c.expected });
    }
  });

  it('leaves a non-prep-scalable food alone at every prep style', () => {
    const idli = cases.find((c) => c.food.id === 'si_idli')!.food;
    const standard = scaleMacros(idli, 2, 'standard');
    expect(scaleMacros(idli, 2, 'home')).toEqual(standard);
    expect(scaleMacros(idli, 2, 'restaurant')).toEqual(standard);
    expect(prepFactors(idli, 'restaurant')).toEqual({ kcal: 1, fat: 1 });
  });

  it('keeps home under standard under hotel for a prep-scalable food', () => {
    const dosa = cases.find((c) => c.food.id === 'si_masala_dosa')!.food;
    const home = scaleMacros(dosa, 1, 'home');
    const standard = scaleMacros(dosa, 1, 'standard');
    const hotel = scaleMacros(dosa, 1, 'restaurant');

    expect(home.kcal).toBe(264);
    expect(standard.kcal).toBe(310);
    expect(hotel.kcal).toBe(388);
    expect(home.fat).toBe(6.6);
    expect(standard.fat).toBe(10.2);
    expect(hotel.fat).toBe(14.8);
    expect(home.protein).toBe(standard.protein);
    expect(hotel.carbs).toBe(standard.carbs);
  });
});
