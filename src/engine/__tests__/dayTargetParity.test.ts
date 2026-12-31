import { describe, expect, it } from 'vitest';
import { getCycledDayTargets } from '../analytics';
import { DEFAULT_PLAN } from '../../db/storage';
import type { DayType, PlanConfig } from '../../types';
import fixture from '../../../shared/day-target-parity.json';

/**
 * The three-figures bug this guards: with carb cycling on, the plan screen showed the plan's own
 * 2,279 kcal, a workout day showed 2,552 (the plan plus 12%) and a rest day showed 2,006. Three
 * numbers for one day, and the same three on the phone.
 *
 * The rule now: the plan's numbers are the workout day, and a rest day takes 12% off. The cases
 * come from `shared/day-target-parity.json`, which the Android unit test reads too, so both
 * platforms are pinned to one table of numbers instead of each asserting its own.
 */
describe('rest and workout day targets match Android', () => {
  const cases = fixture.cases as Array<{
    label: string;
    plan: {
      targetCalories: number;
      targetProtein: number;
      targetFat: number;
      targetCarbs: number;
      carbCycling: boolean;
    };
    dayType: string;
    expected: { kcal: number; protein: number; fat: number; carbs: number };
  }>;

  it('uses the plan’s own numbers for a workout day', () => {
    const plan = { ...DEFAULT_PLAN, targetCalories: 2279 } as PlanConfig;
    const workout = getCycledDayTargets(plan, 'workout');
    expect(workout.targetCalories).toBe(2279);
  });

  it('takes 12% off for a rest day', () => {
    const plan = { ...DEFAULT_PLAN, targetCalories: 2279 } as PlanConfig;
    expect(getCycledDayTargets(plan, 'rest').targetCalories).toBe(2006);
  });

  it('matches every shared fixture case', () => {
    for (const c of cases) {
      const plan = { ...DEFAULT_PLAN, ...c.plan } as PlanConfig;
      const got = getCycledDayTargets(plan, c.dayType as DayType);
      expect({
        label: c.label,
        kcal: got.targetCalories,
        protein: got.targetProtein,
        fat: got.targetFat,
        carbs: got.targetCarbs
      }).toEqual({ label: c.label, ...c.expected });
    }
  });
});
