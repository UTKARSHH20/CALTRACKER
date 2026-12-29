import { describe, expect, it, vi } from 'vitest';
import {
  lookupBarcode,
  mapOffProduct,
  normalizeBarcode,
  searchOpenFoodFacts
} from '../openFoodFacts';
import { scaleMacros } from '../search';

/**
 * Fixtures are real Open Food Facts records, trimmed to the fields the mapper reads:
 * Nutella from the product API, and two search hits for "peanut butter".
 */
const NUTELLA = {
  code: '3017620422003',
  product_name: 'Nutella',
  brands: 'Ferrero, Nutella',
  quantity: '400 g e',
  serving_size: null,
  serving_quantity: null,
  nutriments: {
    'energy-kcal_100g': 539,
    'energy-kj_100g': 2252,
    proteins_100g: 6.3,
    carbohydrates_100g: 57.5,
    fat_100g: 30.9,
    fiber_100g: 0
  }
};

const PEANUT_BUTTER_SERVING = {
  code: '0041220917358',
  product_name: 'Creamy Peanut ButTer Spread',
  brands: 'H-E-B',
  serving_size: '2 thsp (32 g)',
  serving_quantity: 32,
  nutriments: {
    'energy-kcal_100g': 593.75,
    'energy-kj_100g': 2581.25,
    proteins_100g: 21.875,
    carbohydrates_100g: 25,
    fat_100g: 46.875,
    fiber_100g: 6.25
  }
};

const ANDROS = {
  code: '3608580124047',
  product_name: 'Be Nuts ! - Pâte à tartiner Cacahuète',
  brands: 'Andros',
  quantity: '325 g',
  nutriments: {
    'energy-kcal_100g': 614,
    'energy-kj_100g': 2545,
    proteins_100g: 21,
    carbohydrates_100g: 20,
    fat_100g: 49,
    fiber_100g: 4.4
  }
};

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json' }
  });
}

describe('normalizeBarcode', () => {
  it('keeps the barcode lengths the product API can answer for', () => {
    expect(normalizeBarcode('3017620422003')).toBe('3017620422003');
    expect(normalizeBarcode('8901058000917')).toBe('8901058000917');
    expect(normalizeBarcode('041220917358')).toBe('041220917358');
    expect(normalizeBarcode('96385074')).toBe('96385074');
  });

  it('strips spaces and dashes from a typed or scanned code', () => {
    expect(normalizeBarcode(' 3017 6204 22003 ')).toBe('3017620422003');
    expect(normalizeBarcode('3-017620-422003')).toBe('3017620422003');
  });

  it('rejects anything that is not a barcode length', () => {
    expect(normalizeBarcode('')).toBeNull();
    expect(normalizeBarcode('12345')).toBeNull();
    expect(normalizeBarcode('nutella')).toBeNull();
    expect(normalizeBarcode('301762042200311')).toBeNull();
  });
});

describe('mapOffProduct', () => {
  it('maps a per-100 g product into a loggable food', () => {
    const food = mapOffProduct(NUTELLA)!;
    expect(food.id).toBe('off_3017620422003');
    expect(food.name).toBe('Nutella');
    expect(food.unitLabel).toBe('100g');
    expect(food.gramsPerUnit).toBe(100);
    expect(food.kcal).toBe(539);
    expect(food.protein).toBe(6.3);
    expect(food.carbs).toBe(57.5);
    expect(food.fat).toBe(30.9);
    expect(food.isCustom).toBe(true);
    expect(food.prepScalable).toBe(false);
    expect(food.source).toBe('Open Food Facts');
    expect(food.imported).toEqual({ provider: 'openfoodfacts', barcode: '3017620422003' });
    expect(food.estimated).toBeUndefined();
  });

  it('scales per-100 g macros onto a real serving size', () => {
    const food = mapOffProduct(PEANUT_BUTTER_SERVING)!;
    expect(food.unitLabel).toBe('1 serving (32g)');
    expect(food.gramsPerUnit).toBe(32);
    // 593.75 kcal/100 g * 32 g
    expect(food.kcal).toBe(190);
    expect(food.protein).toBe(7);
    expect(food.fat).toBe(15);
    expect(food.carbs).toBe(8);
  });

  it('keeps the brand out of the name when the product name already has it', () => {
    expect(mapOffProduct(NUTELLA)!.name).toBe('Nutella');
    expect(mapOffProduct(ANDROS)!.name).toBe('Be Nuts ! - Pâte à tartiner Cacahuète (Andros)');
  });

  it('falls back to kJ when the label has no kcal', () => {
    const food = mapOffProduct({
      code: '12345678',
      product_name: 'Oat drink',
      nutriments: { 'energy-kj_100g': 176, proteins_100g: 1, carbohydrates_100g: 6.7, fat_100g: 1.5 }
    })!;
    expect(food.kcal).toBe(42); // 176 / 4.184
    expect(food.estimated).toBeUndefined();
  });

  it('estimates energy from macros when the label has none, and marks it', () => {
    const food = mapOffProduct({
      code: '12345678',
      product_name: 'Unknown energy bar',
      nutriments: { proteins_100g: 10, carbohydrates_100g: 20, fat_100g: 5 }
    })!;
    expect(food.kcal).toBe(165); // 10*4 + 20*4 + 5*9
    expect(food.estimated).toBe(true);
  });

  it('marks a product that has only energy as estimated', () => {
    const food = mapOffProduct({
      code: '12345678',
      product_name: 'Mystery juice',
      nutriments: { 'energy-kcal_100g': 45 }
    })!;
    expect(food.kcal).toBe(45);
    expect(food.estimated).toBe(true);
  });

  it('refuses records that cannot be logged or identified', () => {
    expect(mapOffProduct({ product_name: 'No barcode', nutriments: { 'energy-kcal_100g': 100 } })).toBeNull();
    expect(mapOffProduct({ code: '3017620422003', nutriments: { 'energy-kcal_100g': 100 } })).toBeNull();
    expect(mapOffProduct({ code: '3017620422003', product_name: 'Zero', nutriments: {} })).toBeNull();
    expect(
      mapOffProduct({
        code: '3017620422003',
        product_name: 'All zero',
        nutriments: { 'energy-kcal_100g': 0, proteins_100g: 0, carbohydrates_100g: 0, fat_100g: 0 }
      })
    ).toBeNull();
  });

  it('produces macros the logger scales like any other food', () => {
    const food = mapOffProduct(PEANUT_BUTTER_SERVING)!;
    const half = scaleMacros(food, 0.5, 'standard');
    expect(half.kcal).toBe(95);
    expect(half.protein).toBe(3.5);
  });
});

describe('searchOpenFoodFacts', () => {
  it('sends only the search text, and no credentials', async () => {
    const fetchImpl = vi.fn(async () => jsonResponse({ products: [NUTELLA, ANDROS] }));
    const foods = await searchOpenFoodFacts('peanut butter', { fetchImpl });

    expect(foods.map((f) => f.id)).toEqual(['off_3017620422003', 'off_3608580124047']);
    expect(fetchImpl).toHaveBeenCalledTimes(1);

    const [url, init] = fetchImpl.mock.calls[0] as unknown as [string, RequestInit];
    const parsed = new URL(url);
    expect(parsed.hostname).toBe('world.openfoodfacts.org');
    expect(parsed.searchParams.get('search_terms')).toBe('peanut butter');
    expect(parsed.searchParams.get('json')).toBe('1');
    // Nothing identifying rides along: no user id, no device id, no page or history fields.
    const keys = Array.from(parsed.searchParams.keys()).sort();
    expect(keys).toEqual(
      ['action', 'fields', 'json', 'page_size', 'search_simple', 'search_terms'].sort()
    );
    expect(init.credentials).toBe('omit');
    expect(init.referrerPolicy).toBe('no-referrer');
  });

  it('drops duplicates and unloggable records', async () => {
    const fetchImpl = vi.fn(async () =>
      jsonResponse({
        products: [NUTELLA, NUTELLA, { code: '3017620422003', product_name: 'No macros' }, ANDROS]
      })
    );
    const foods = await searchOpenFoodFacts('peanut butter', { fetchImpl });
    expect(foods.map((f) => f.id)).toEqual(['off_3017620422003', 'off_3608580124047']);
  });

  it('does not hit the network for a one-letter query', async () => {
    const fetchImpl = vi.fn(async () => jsonResponse({ products: [] }));
    expect(await searchOpenFoodFacts('a', { fetchImpl })).toEqual([]);
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it('throws instead of returning an empty list when the service errors', async () => {
    const fetchImpl = vi.fn(async () => jsonResponse({ error: 'nope' }, 503));
    await expect(searchOpenFoodFacts('peanut butter', { fetchImpl })).rejects.toThrow('503');
  });
});

describe('lookupBarcode', () => {
  it('returns the product for a known barcode', async () => {
    const fetchImpl = vi.fn(async () => jsonResponse({ status: 1, product: NUTELLA }));
    const food = await lookupBarcode('3017620422003', { fetchImpl });
    expect(food?.name).toBe('Nutella');
    const [url] = fetchImpl.mock.calls[0] as unknown as [string];
    expect(new URL(url).pathname).toBe('/api/v2/product/3017620422003.json');
  });

  it('returns null for an unknown barcode instead of throwing', async () => {
    const fetchImpl = vi.fn(async () =>
      jsonResponse({ code: '8901058000917', status: 0, status_verbose: 'product not found' })
    );
    expect(await lookupBarcode('8901058000917', { fetchImpl })).toBeNull();
  });

  it('returns null without a request when the code is not a barcode', async () => {
    const fetchImpl = vi.fn(async () => jsonResponse({ status: 1, product: NUTELLA }));
    expect(await lookupBarcode('abc', { fetchImpl })).toBeNull();
    expect(fetchImpl).not.toHaveBeenCalled();
  });
});
