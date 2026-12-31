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

/**
 * The shared week as food ids the app can store.
 *
 * A first-time visitor has no saved mess menu, so the editor opened blank and there was nothing to
 * tick. These are the dishes the app itself has for the day, matched to the food list by name and
 * then by alias; anything that does not match is reported rather than silently dropped.
 */
export function foodIdsForDishes(
  dishes: MessDish[],
  foods: Array<{ id: string; name: string; aliases?: string[] }>
): { ids: string[]; unmatched: string[] } {
  const norm = (s: string) => s.toLowerCase().replace(/[^a-z0-9 ]+/g, ' ').replace(/\s+/g, ' ').trim();
  const ids: string[] = [];
  const unmatched: string[] = [];
  for (const dish of dishes) {
    const want = norm(dish.name);
    if (!want) continue;
    const hit =
      foods.find((f) => norm(f.name) === want) ??
      foods.find((f) => [f.name, ...(f.aliases ?? [])].some((n) => norm(n) === want)) ??
      foods.find((f) => norm(f.name).includes(want) || want.includes(norm(f.name)));
    if (hit) {
      if (!ids.includes(hit.id)) ids.push(hit.id);
    } else {
      unmatched.push(dish.name);
    }
  }
  return { ids, unmatched };
}
