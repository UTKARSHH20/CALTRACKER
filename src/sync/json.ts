/**
 * Stable JSON, so two engines can be compared by string equality.
 *
 * Object keys are sorted, and numbers are printed without a trailing `.0` and with at most six
 * decimals, which is the same format the Android engine writes
 * (`SyncJson.kt`). Only used to compare states in tests and to keep stored state diffable; the
 * merge rule never depends on it.
 */
export function canonicalJson(value: unknown): string {
  if (value === null || value === undefined) return 'null';
  switch (typeof value) {
    case 'number':
      return canonicalNumber(value);
    case 'boolean':
      return value ? 'true' : 'false';
    case 'string':
      return JSON.stringify(value);
    case 'object': {
      if (Array.isArray(value)) return `[${value.map(canonicalJson).join(',')}]`;
      const obj = value as Record<string, unknown>;
      const keys = Object.keys(obj)
        .filter((k) => obj[k] !== undefined)
        .sort();
      return `{${keys.map((k) => `${JSON.stringify(k)}:${canonicalJson(obj[k])}`).join(',')}}`;
    }
    default:
      throw new Error(`cannot canonicalise a ${typeof value}`);
  }
}

function canonicalNumber(n: number): string {
  if (!Number.isFinite(n)) throw new Error('cannot canonicalise a non-finite number');
  if (Number.isInteger(n) && Math.abs(n) < 1e15) return String(n);
  return n.toFixed(6).replace(/0+$/, '').replace(/\.$/, '');
}
