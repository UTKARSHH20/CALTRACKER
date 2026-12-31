import raw from '../../shared/mess-week.json';

/**
 * The hostel mess week, as the Android app has it.
 *
 * `shared/mess-week.json` is generated from the app's transcription by
 * `scripts/generate-mess-week.py`, and a Kotlin test keeps the two in step. This module is the web
 * side of that: the site can show the week a first-time visitor has never seen, instead of the
 * "No mess menu for today" it used to open with.
 */
export interface MessDish {
  name: string;
  kcal: number;
  protein: number;
  carbs: number;
  fat: number;
  unit: string;
}

interface MessMeal {
  dishes?: MessDish[];
  rice?: MessDish;
  roti?: MessDish;
}

const WEEK = raw as unknown as Record<string, Record<string, MessMeal>>;

export const MESS_MEALS = ['breakfast', 'lunch', 'snacks', 'dinner'] as const;

export function messDay(dayIndex: number): Record<string, MessMeal> {
  return WEEK[String(dayIndex)] ?? {};
}

/**
 * The day's dishes, with the staple the meal is set to rather than both rice and roti, which is
 * how the app counts a day and why Wednesday reads 2,748 kcal on both.
 */
export function messDishesFor(dayIndex: number): MessDish[] {
  const day = messDay(dayIndex);
  const out: MessDish[] = [];
  for (const key of MESS_MEALS) {
    const meal = day[key];
    if (!meal) continue;
    if (meal.rice) out.push(meal.rice);
    else if (meal.roti) out.push(meal.roti);
    for (const dish of meal.dishes ?? []) out.push(dish);
  }
  return out;
}

export function messDayKcal(dayIndex: number): number {
  return messDishesFor(dayIndex).reduce((sum, dish) => sum + dish.kcal, 0);
}

export function messMealLabel(key: string): string {
  return key.charAt(0).toUpperCase() + key.slice(1);
}
