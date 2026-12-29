import { describe, expect, it, vi } from 'vitest';
import indianFoodsJson from '../../data/indianFoods.json';
import type { FoodItem } from '../../types';
import {
  GEMMA_PROVIDER,
  PHOTO_SCAN_DEFAULT_MODEL,
  PhotoScanError,
  RECOGNITION_PROMPT,
  attachFood,
  buildPhotoLogEntries,
  findFoodForName,
  matchRecognisedFoods,
  parseRecognition,
  recognisePhoto,
  recomputeItem,
  scanTotals
} from '../photoScan';
import { scaleMacrosByGrams } from '../search';

const FOODS = indianFoodsJson as FoodItem[];
const idli = FOODS.find((f) => f.id === 'si_idli')!;
const masalaDosa = FOODS.find((f) => f.id === 'si_masala_dosa')!;

describe('parseRecognition', () => {
  it('reads a plain JSON array', () => {
    const items = parseRecognition('[{"name":"idli","grams":100,"confidence":0.9}]');
    expect(items).toHaveLength(1);
    expect(items[0]).toMatchObject({ name: 'idli', grams: 100, confidence: 0.9 });
  });

  it('reads JSON inside a markdown fence', () => {
    const items = parseRecognition('```json\n[{"name":"masala dosa","grams":180}]\n```');
    expect(items[0].name).toBe('masala dosa');
    expect(items[0].grams).toBe(180);
  });

  it('reads a JSON array wrapped in prose', () => {
    const items = parseRecognition(
      'Here is what I see:\n[{"name":"sambar","grams":120}]\nHope that helps.'
    );
    expect(items).toHaveLength(1);
    expect(items[0].name).toBe('sambar');
  });

  it('reads an object with an items key', () => {
    const items = parseRecognition('{"items":[{"name":"curd rice","grams":"220 g"}]}');
    expect(items[0]).toMatchObject({ name: 'curd rice', grams: 220 });
  });

  it('clamps silly portions and drops unusable entries', () => {
    const items = parseRecognition(
      '[{"name":"idli","grams":0},{"name":"","grams":100},{"name":"dosa","grams":90000},{"nope":1}]'
    );
    expect(items.map((i) => [i.name, i.grams])).toEqual([
      ['idli', 1],
      ['dosa', 2000]
    ]);
  });

  it('keeps at most 12 foods', () => {
    const many = Array.from({ length: 20 }, (_, i) => ({ name: `food ${i}`, grams: 100 }));
    expect(parseRecognition(JSON.stringify(many))).toHaveLength(12);
  });

  it('carries the model macros when it gives them', () => {
    const items = parseRecognition(
      '[{"name":"unknown dish","grams":200,"kcal":300,"protein":10,"carbs":40,"fat":8}]'
    );
    expect(items[0].modelMacros).toEqual({ kcal: 300, protein: 10, carbs: 40, fat: 8, fiber: 0 });
  });

  it('refuses a reply that is not a list', () => {
    expect(() => parseRecognition('I cannot see any food here.')).toThrow(PhotoScanError);
  });

  it('refuses an empty list rather than pretending it read something', () => {
    expect(() => parseRecognition('[]')).toThrow(/No food/);
  });
});

describe('findFoodForName', () => {
  it('matches an exact name', () => {
    expect(findFoodForName('Masala Dosa', FOODS)?.id).toBe('si_masala_dosa');
  });

  it('matches an alias', () => {
    expect(findFoodForName('idly', FOODS)?.id).toBe('si_idli');
    expect(findFoodForName('thayir sadam', FOODS)?.id).toBe('rm_curd_rice');
  });

  it('ignores counts and stopwords', () => {
    expect(findFoodForName('2 idli', FOODS)?.id).toBe('si_idli');
    expect(findFoodForName('a bowl of curd rice', FOODS)?.id).toBe('rm_curd_rice');
  });

  it('matches a word that sits inside a longer table name', () => {
    expect(findFoodForName('sambar', FOODS)?.id).toBe('ss_tiffin_sambar');
  });

  it('returns nothing for a dish that is not in the table', () => {
    expect(findFoodForName('truffle risotto', FOODS)).toBeNull();
    expect(findFoodForName('', FOODS)).toBeNull();
  });

  it('matches a dish by its headline name', () => {
    expect(findFoodForName('chapati', FOODS)?.id).toBe('pi_chapati');
  });

  it('refuses an ambiguous name instead of guessing', () => {
    // Several dosas contain the word; nothing says which one was on the plate.
    expect(findFoodForName('dosa', FOODS)).toBeNull();
  });

  it('prefers a custom food over a builtin of the same name', () => {
    const custom: FoodItem = {
      ...idli,
      id: 'custom_idli',
      name: 'Idli (Steamed)',
      isCustom: true
    };
    expect(findFoodForName('idli', [...FOODS, custom])?.id).toBe('custom_idli');
  });
});

describe('matchRecognisedFoods', () => {
  it('takes macros from the table, not from the model, when the food matches', () => {
    const [item] = matchRecognisedFoods(
      [
        {
          name: 'idli',
          grams: 100,
          modelMacros: { kcal: 999, protein: 99, carbs: 99, fat: 99, fiber: 99 }
        }
      ],
      FOODS
    );
    expect(item.source).toBe('library');
    expect(item.foodId).toBe('si_idli');
    expect(item.displayName).toBe(idli.name);
    expect(item.macros).toEqual(scaleMacrosByGrams(idli, 100, 'standard'));
  });

  it('labels an unmatched food as an estimate and keeps the model numbers', () => {
    const [item] = matchRecognisedFoods(
      [
        {
          name: 'truffle risotto',
          grams: 250,
          modelMacros: { kcal: 420, protein: 12, carbs: 55, fat: 16, fiber: 2 }
        }
      ],
      FOODS
    );
    expect(item.source).toBe('estimate');
    expect(item.foodId).toBeUndefined();
    expect(item.macros.kcal).toBe(420);
  });

  it('marks a matched custom food as custom', () => {
    const custom: FoodItem = { ...masalaDosa, id: 'custom_md', name: 'Amma Masala Dosa', isCustom: true };
    const [item] = matchRecognisedFoods([{ name: 'amma masala dosa', grams: 180 }], [...FOODS, custom]);
    expect(item.source).toBe('custom');
    expect(item.foodId).toBe('custom_md');
  });

  it('starts every row included so the person can untick it', () => {
    const items = matchRecognisedFoods([{ name: 'idli', grams: 100 }], FOODS);
    expect(items[0].included).toBe(true);
  });
});

describe('review edits', () => {
  it('recomputes a matched row from the table when the portion changes', () => {
    const [item] = matchRecognisedFoods([{ name: 'idli', grams: 100 }], FOODS);
    const edited = recomputeItem(item, FOODS, 200);
    expect(edited.grams).toBe(200);
    expect(edited.macros).toEqual(scaleMacrosByGrams(idli, 200, 'standard'));
  });

  it('scales an estimate proportionally when the portion changes', () => {
    const [item] = matchRecognisedFoods(
      [
        {
          name: 'truffle risotto',
          grams: 200,
          modelMacros: { kcal: 400, protein: 10, carbs: 50, fat: 14, fiber: 2 }
        }
      ],
      FOODS
    );
    const edited = recomputeItem(item, FOODS, 100);
    expect(edited.macros.kcal).toBe(200);
    expect(edited.macros.protein).toBe(5);
    expect(edited.macros.fat).toBe(7);
  });

  it('lets an estimate be swapped onto a food from the table', () => {
    const [item] = matchRecognisedFoods([{ name: 'truffle risotto', grams: 100 }], FOODS);
    const attached = attachFood(item, idli);
    expect(attached.source).toBe('library');
    expect(attached.foodId).toBe('si_idli');
    expect(attached.macros).toEqual(scaleMacrosByGrams(idli, 100, 'standard'));
  });
});

describe('scanTotals and buildPhotoLogEntries', () => {
  it('adds up only the ticked rows', () => {
    const items = matchRecognisedFoods(
      [
        { name: 'idli', grams: 100 },
        { name: 'truffle risotto', grams: 200, modelMacros: { kcal: 400, protein: 10, carbs: 50, fat: 14, fiber: 2 } }
      ],
      FOODS
    );
    const all = scanTotals(items);
    const onlyFirst = scanTotals([{ ...items[0], included: true }, { ...items[1], included: false }]);
    expect(all.kcal).toBeGreaterThan(onlyFirst.kcal);
    expect(onlyFirst.kcal).toBe(scaleMacrosByGrams(idli, 100, 'standard').kcal);
  });

  it('logs a matched food as a real quantity of that table entry', () => {
    const items = matchRecognisedFoods([{ name: 'idli', grams: 150 }], FOODS);
    const entries = buildPhotoLogEntries(items, FOODS, '2026-12-30', 13);
    expect(entries).toHaveLength(1);
    expect(entries[0]).toMatchObject({
      date: '2026-12-30',
      hour: 13,
      foodId: 'si_idli',
      name: idli.name,
      unitLabel: idli.unitLabel,
      quantity: 3,
      prepStyle: 'standard'
    });
    expect(entries[0].kcal).toBe(scaleMacrosByGrams(idli, 150, 'standard').kcal);
  });

  it('logs an unmatched food as a clearly one-off estimate entry', () => {
    const items = matchRecognisedFoods(
      [{ name: 'truffle risotto', grams: 200, modelMacros: { kcal: 400, protein: 10, carbs: 50, fat: 14, fiber: 2 } }],
      FOODS
    );
    const entries = buildPhotoLogEntries(items, FOODS, '2026-12-30', 20);
    expect(entries[0]).toMatchObject({
      foodId: 'photo_estimate',
      name: 'truffle risotto',
      unitLabel: '200g',
      quantity: 1,
      kcal: 400
    });
  });

  it('logs nothing for unticked rows, and nothing at all when every row is unticked', () => {
    const items = matchRecognisedFoods([{ name: 'idli', grams: 100 }, { name: 'sambar', grams: 150 }], FOODS);
    expect(buildPhotoLogEntries(items.map((i) => ({ ...i, included: false })), FOODS, '2026-12-30', 9)).toEqual([]);
    expect(buildPhotoLogEntries(items, FOODS, '2026-12-30', 9)).toHaveLength(2);
  });
});

describe('recognisePhoto', () => {
  const image = { base64: 'aGVsbG8=', mimeType: 'image/jpeg' };

  function reply(text: string, status = 200): Response {
    return {
      ok: status >= 200 && status < 300,
      status,
      json: async () => ({ candidates: [{ content: { parts: [{ text }] } }] })
    } as unknown as Response;
  }

  it('posts the image and the prompt to the documented Gemma endpoint, with the key in a header', async () => {
    const fetchImpl = vi.fn(async () => reply('[{"name":"idli","grams":100}]'));
    const result = await recognisePhoto({
      image,
      apiKey: 'test-key',
      fetchImpl: fetchImpl as unknown as typeof fetch
    });

    const [url, init] = fetchImpl.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe(
      `https://generativelanguage.googleapis.com/v1beta/models/${PHOTO_SCAN_DEFAULT_MODEL}:generateContent`
    );
    expect(url).not.toContain('test-key');
    expect((init.headers as Record<string, string>)['x-goog-api-key']).toBe('test-key');
    const body = JSON.parse(String(init.body));
    expect(body.contents[0].parts[0].inline_data).toEqual({ mime_type: 'image/jpeg', data: 'aGVsbG8=' });
    expect(body.contents[0].parts[1].text).toBe(RECOGNITION_PROMPT);
    expect(result.items[0].name).toBe('idli');
    expect(result.providerId).toBe(GEMMA_PROVIDER.id);
  });

  it('honours a model override', async () => {
    const fetchImpl = vi.fn(async () => reply('[{"name":"idli","grams":100}]'));
    await recognisePhoto({
      image,
      apiKey: 'k',
      model: 'gemma-4-31b-it',
      fetchImpl: fetchImpl as unknown as typeof fetch
    });
    const [url] = fetchImpl.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toContain('gemma-4-31b-it');
  });

  it('refuses to call anything without a key', async () => {
    const fetchImpl = vi.fn();
    await expect(
      recognisePhoto({ image, apiKey: '  ', fetchImpl: fetchImpl as unknown as typeof fetch })
    ).rejects.toMatchObject({ code: 'no-key' });
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it('turns a rejected key into a readable message', async () => {
    const fetchImpl = vi.fn(async () => reply('nope', 401));
    await expect(
      recognisePhoto({ image, apiKey: 'bad', fetchImpl: fetchImpl as unknown as typeof fetch })
    ).rejects.toMatchObject({ code: 'auth' });
  });

  it('turns rate limiting into a readable message', async () => {
    const fetchImpl = vi.fn(async () => reply('slow down', 429));
    await expect(
      recognisePhoto({ image, apiKey: 'k', fetchImpl: fetchImpl as unknown as typeof fetch })
    ).rejects.toMatchObject({ code: 'rate' });
  });

  it('turns a network failure into a readable message', async () => {
    const fetchImpl = vi.fn(async () => {
      throw new TypeError('Failed to fetch');
    });
    await expect(
      recognisePhoto({ image, apiKey: 'k', fetchImpl: fetchImpl as unknown as typeof fetch })
    ).rejects.toMatchObject({ code: 'network' });
  });

  it('reports a photo with no food instead of inventing a row', async () => {
    const fetchImpl = vi.fn(async () => reply('[]'));
    await expect(
      recognisePhoto({ image, apiKey: 'k', fetchImpl: fetchImpl as unknown as typeof fetch })
    ).rejects.toMatchObject({ code: 'no-food' });
  });
});
