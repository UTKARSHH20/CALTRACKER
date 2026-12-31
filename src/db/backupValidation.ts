/**
 * The backup contract, in one place.
 *
 * A backup file moves between the two apps: export on the web, restore on the phone, and the other
 * way round. The phone's side is `BackupCodec` in `android/.../data/BackupCodec.kt`, which writes
 * and reads exactly these keys. This validator is the web's half of that contract, kept out of the
 * database code so it can be tested without IndexedDB, and pinned against the same fixture the
 * phone reads (`shared/backup-parity.json`).
 */

const isObj = (v: unknown): v is Record<string, unknown> =>
  typeof v === 'object' && v !== null && !Array.isArray(v);

const hasStringKey = (items: unknown, key: string): boolean =>
  items === undefined ||
  (Array.isArray(items) &&
    items.every((item) => isObj(item) && typeof item[key] === 'string' && item[key].length > 0));

/** Throws the same message the import has always thrown, so callers keep their wording. */
export function validateBackupPayload(payload: unknown): void {
  if (
    !isObj(payload) ||
    payload.version !== 1 ||
    !Array.isArray(payload.logs) ||
    !hasStringKey(payload.logs, 'id') ||
    !hasStringKey(payload.dayMeta, 'date') ||
    !hasStringKey(payload.weights, 'date') ||
    !hasStringKey(payload.customFoods, 'id') ||
    !hasStringKey(payload.recipes, 'id') ||
    (payload.plan !== undefined && !isObj(payload.plan)) ||
    (payload.settings !== undefined && !isObj(payload.settings))
  ) {
    throw new Error('Invalid backup format');
  }
}
