import type { DayMeta, LogEntry, PlanConfig, AppSettings, SavedRecipe, WeightEntry, FoodItem } from '../types';
import type { SyncEngine } from './engine';

/**
 * How the app's own collections map onto sync records. The value stored in an operation is the
 * same object the app already keeps (and the backup already writes), so nothing about the backup
 * format changes and a record pulled from another device drops straight into the existing stores.
 */
export const SYNC_KINDS = ['log', 'dayMeta', 'weight', 'customFood', 'recipe', 'plan', 'settings'] as const;

export type SyncKind = (typeof SYNC_KINDS)[number];

/** The key used for the records there is only one of. */
export const SINGLETON_KEY = 'singleton';

/** The key one item uses inside its kind. */
export function recordKey(kind: SyncKind, item: { id?: string; date?: string }): string {
  switch (kind) {
    case 'log':
    case 'customFood':
    case 'recipe':
      if (!item.id) throw new Error(`a ${kind} needs an id`);
      return item.id;
    case 'dayMeta':
    case 'weight':
      if (!item.date) throw new Error(`a ${kind} needs a date`);
      return item.date;
    case 'plan':
    case 'settings':
      return SINGLETON_KEY;
  }
}

export function putLog(engine: SyncEngine, entry: LogEntry) {
  return engine.put('log', recordKey('log', entry), entry);
}

export function putDayMeta(engine: SyncEngine, meta: DayMeta) {
  return engine.put('dayMeta', recordKey('dayMeta', meta), meta);
}

export function putWeight(engine: SyncEngine, entry: WeightEntry) {
  return engine.put('weight', recordKey('weight', entry), entry);
}

export function putCustomFood(engine: SyncEngine, food: FoodItem) {
  return engine.put('customFood', recordKey('customFood', food), food);
}

export function putRecipe(engine: SyncEngine, recipe: SavedRecipe) {
  return engine.put('recipe', recordKey('recipe', recipe), recipe);
}

export function putPlan(engine: SyncEngine, plan: PlanConfig) {
  return engine.put('plan', SINGLETON_KEY, plan);
}

export function putSettings(engine: SyncEngine, settings: AppSettings) {
  return engine.put('settings', SINGLETON_KEY, settings);
}

export function removeLog(engine: SyncEngine, id: string) {
  return engine.remove('log', id);
}

export function removeWeight(engine: SyncEngine, date: string) {
  return engine.remove('weight', date);
}

export function removeCustomFood(engine: SyncEngine, id: string) {
  return engine.remove('customFood', id);
}

export function removeRecipe(engine: SyncEngine, id: string) {
  return engine.remove('recipe', id);
}
