import type { FoodItem } from '../types';

/**
 * Open Food Facts lookup, so anything with a label can be logged without typing its macros by
 * hand. Open Food Facts is free and keyless: no account, no API key, nothing to register.
 *
 * Privacy, because this is the app's first network call:
 * - Only the search text (or a barcode) leaves the device. No ids, no history, no device info.
 * - `credentials: 'omit'` and `referrerPolicy: 'no-referrer'` so no cookies or referrer ride along.
 * - The query is never stored locally either, and nothing is sent unless the user asks for a
 *   worldwide search. With the network off the local food library keeps working untouched.
 *
 * Open Food Facts asks clients to stay under roughly 10 searches a minute, so callers should
 * debounce; `MIN_SEARCH_GAP_MS` is the floor this module documents for the UI.
 */

const SEARCH_ENDPOINT = 'https://world.openfoodfacts.org/cgi/search.pl';
const PRODUCT_ENDPOINT = 'https://world.openfoodfacts.org/api/v2/product';

const SEARCH_FIELDS = [
  'code',
  'product_name',
  'product_name_en',
  'brands',
  'quantity',
  'serving_size',
  'serving_quantity',
  'nutriments'
].join(',');

const TIMEOUT_MS = 9000;

/** Open Food Facts asks for at most about 10 searches a minute. */
export const MIN_SEARCH_GAP_MS = 3000;

/** Marks a food that came from Open Food Facts, so the UI can label it and cache it. */
export const OFF_SOURCE = 'Open Food Facts';

export const OFF_PROVIDER = 'openfoodfacts';

export interface OffProduct {
  code?: string | number | null;
  product_name?: string | null;
  product_name_en?: string | null;
  brands?: string | null;
  quantity?: string | null;
  serving_size?: string | null;
  serving_quantity?: number | string | null;
  nutriments?: Record<string, unknown> | null;
}

export interface OffRequestOptions {
  /** Cancel an in-flight request, e.g. when the sheet closes or the query changes. */
  signal?: AbortSignal;
  /** Injectable for tests. */
  fetchImpl?: typeof fetch;
  timeoutMs?: number;
}

function num(value: unknown): number | null {
  if (typeof value === 'number') return Number.isFinite(value) ? value : null;
  if (typeof value === 'string' && value.trim() !== '') {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : null;
  }
  return null;
}

function text(value: unknown): string {
  return typeof value === 'string' ? value.replace(/\s+/g, ' ').trim() : '';
}

function round1(value: number): number {
  return Math.round(value * 10) / 10;
}

/**
 * Accepts a typed or scanned barcode. EAN-8, UPC-A, EAN-13 and GTIN-14 are the lengths the
 * product API can answer for; anything else is a typo rather than a lookup.
 */
export function normalizeBarcode(raw: string): string | null {
  const digits = (raw ?? '').replace(/[^0-9]/g, '');
  if (digits.length !== 8 && digits.length !== 12 && digits.length !== 13 && digits.length !== 14) {
    return null;
  }
  return digits;
}

/** Grams in one serving, from `serving_quantity` or a "(32 g)" hint in `serving_size`. */
function parseServingGrams(product: OffProduct): number | null {
  const direct = num(product.serving_quantity);
  if (direct !== null && direct > 0 && direct <= 5000) return direct;
  const fromText = /(\d+(?:[.,]\d+)?)\s*g\b/i.exec(text(product.serving_size));
  if (fromText) {
    const grams = Number(fromText[1].replace(',', '.'));
    if (Number.isFinite(grams) && grams > 0 && grams <= 5000) return grams;
  }
  return null;
}

/**
 * Turns one Open Food Facts product into a loggable food, or null when the record cannot be
 * logged (no barcode, no name, no usable energy). Macros arrive per 100 g and are stored per
 * serving, which is what `scaleMacros` multiplies by quantity.
 */
export function mapOffProduct(product: OffProduct): FoodItem | null {
  if (!product) return null;

  const code = product.code === undefined || product.code === null ? null : normalizeBarcode(String(product.code));
  if (!code) return null;

  const name = text(product.product_name) || text(product.product_name_en);
  if (!name) return null;

  // "Ferrero, Nutella" for a product already called Nutella should stay "Nutella": only add a
  // brand when none of the listed brands is in the name, so search results stay readable.
  const brands = text(product.brands)
    .split(',')
    .map((part) => part.trim())
    .filter(Boolean);
  const lowerName = name.toLowerCase();
  const brandAlreadyInName = brands.some((brand) => lowerName.includes(brand.toLowerCase()));
  const displayName = brands.length > 0 && !brandAlreadyInName ? `${name} (${brands[0]})` : name;

  const nutriments = product.nutriments ?? {};
  const protein = num(nutriments['proteins_100g']) ?? 0;
  const carbs = num(nutriments['carbohydrates_100g']) ?? 0;
  const fat = num(nutriments['fat_100g']) ?? 0;
  const fiber = num(nutriments['fiber_100g']) ?? 0;

  let estimated = false;
  let kcal = num(nutriments['energy-kcal_100g']) ?? num(nutriments['energy-kcal']);
  if (kcal === null) {
    const kj =
      num(nutriments['energy-kj_100g']) ?? num(nutriments['energy-kj']) ?? num(nutriments['energy_100g']);
    if (kj !== null && kj > 0) kcal = kj / 4.184;
  }
  if (kcal === null) {
    // Nothing but macros on the label: 4/4/9 is the standard estimate, and the UI marks it "est.".
    kcal = protein * 4 + carbs * 4 + fat * 9;
    estimated = true;
  }
  if (!(kcal > 0)) return null;
  if (protein === 0 && carbs === 0 && fat === 0) estimated = true;

  const servingGrams = parseServingGrams(product);
  const gramsPerUnit = servingGrams ?? 100;
  const factor = gramsPerUnit / 100;

  return {
    id: `off_${code}`,
    name: displayName,
    category: 'pan_indian',
    unitLabel: servingGrams ? `1 serving (${Math.round(servingGrams)}g)` : '100g',
    gramsPerUnit,
    kcal: Math.round(kcal * factor),
    protein: round1(protein * factor),
    carbs: round1(carbs * factor),
    fat: round1(fat * factor),
    fiber: round1(fiber * factor),
    prepScalable: false,
    isCustom: true,
    source: OFF_SOURCE,
    imported: { provider: OFF_PROVIDER, barcode: code },
    ...(estimated ? { estimated: true } : {})
  };
}

async function getJson(url: string, options: OffRequestOptions): Promise<unknown> {
  const fetchImpl = options.fetchImpl ?? fetch;
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), options.timeoutMs ?? TIMEOUT_MS);
  const onAbort = () => controller.abort();
  options.signal?.addEventListener('abort', onAbort);

  try {
    const response = await fetchImpl(url, {
      method: 'GET',
      credentials: 'omit',
      referrerPolicy: 'no-referrer',
      signal: controller.signal
    });
    if (!response.ok) {
      throw new Error(`Open Food Facts answered ${response.status}`);
    }
    return await response.json();
  } finally {
    clearTimeout(timeout);
    options.signal?.removeEventListener('abort', onAbort);
  }
}

/**
 * Full-text search over packaged food worldwide. Returns foods that are ready to log, in the
 * order Open Food Facts ranked them, deduplicated by barcode.
 */
export async function searchOpenFoodFacts(
  query: string,
  options: OffRequestOptions & { limit?: number } = {}
): Promise<FoodItem[]> {
  const terms = query.trim();
  if (terms.length < 2) return [];
  const limit = Math.min(Math.max(options.limit ?? 15, 1), 50);

  const url = new URL(SEARCH_ENDPOINT);
  url.searchParams.set('search_terms', terms);
  url.searchParams.set('search_simple', '1');
  url.searchParams.set('action', 'process');
  url.searchParams.set('json', '1');
  url.searchParams.set('page_size', String(limit));
  url.searchParams.set('fields', SEARCH_FIELDS);

  const payload = (await getJson(url.toString(), options)) as { products?: OffProduct[] };
  const products = Array.isArray(payload?.products) ? payload.products : [];

  const seen = new Set<string>();
  const foods: FoodItem[] = [];
  for (const product of products) {
    const food = mapOffProduct(product);
    if (!food || seen.has(food.id)) continue;
    seen.add(food.id);
    foods.push(food);
    if (foods.length >= limit) break;
  }
  return foods;
}

/** One product by barcode. Returns null when Open Food Facts does not know the code. */
export async function lookupBarcode(
  barcode: string,
  options: OffRequestOptions = {}
): Promise<FoodItem | null> {
  const code = normalizeBarcode(barcode);
  if (!code) return null;

  const url = new URL(`${PRODUCT_ENDPOINT}/${code}.json`);
  url.searchParams.set('fields', SEARCH_FIELDS);

  const payload = (await getJson(url.toString(), options)) as {
    status?: number;
    product?: OffProduct;
  };
  if (!payload || payload.status === 0 || !payload.product) return null;
  return mapOffProduct(payload.product);
}
