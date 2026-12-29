import type { FoodItem, LogEntry, PrepStyle } from '../types';
import { scaleMacrosByGrams } from './search';

/**
 * Photo food scanning: recognition only.
 *
 * The vision model is asked to name the foods in a photo and estimate the portion. It is NOT
 * trusted for calories or macros. Its names are matched against the app's own food table (and the
 * user's custom foods), and the numbers come from there. Only when nothing matches does the
 * model's own estimate get used, and every item built that way is labelled `estimate` so the UI
 * can say so.
 *
 * Nothing here logs anything. `buildPhotoLogEntries` is called by the review screen after the
 * person has looked at the list, which is the only path from a photo to a log entry.
 *
 * The provider is an interface with one implementation (Gemma 4 through Google AI Studio).
 * Another vision model can be added by writing one more `VisionProvider` and registering it in
 * `VISION_PROVIDERS`; the prompt, the parser, the matching and the review flow do not change.
 * See docs/photo-scan.md.
 */

export const PHOTO_SCAN_PROVIDER_ID = 'gemma-ai-studio';

/**
 * Read from Google's Gemma docs, "Run Gemma with the Gemini API" (gemma.ai/deployment/gemini-api/,
 * read 2026-12-30): the Gemini API hosts `gemma-4-26b-a4b-it` and `gemma-4-31b-it`, both of which
 * take image input through `generateContent`. The 26B MoE is the default because it is the lighter
 * of the two on quota.
 */
export const PHOTO_SCAN_DEFAULT_MODEL = 'gemma-4-26b-a4b-it';
export const PHOTO_SCAN_MODELS = ['gemma-4-26b-a4b-it', 'gemma-4-31b-it'] as const;

export interface VisionImage {
  /** Base64 of the image bytes, no `data:` prefix. */
  base64: string;
  mimeType: string;
}

export interface VisionProvider {
  id: string;
  label: string;
  defaultModel: string;
  /** Where the user gets a key. */
  keyUrl: string;
  /** Docs page this provider's request shape was read from. */
  docsUrl: string;
  buildRequest(
    model: string,
    image: VisionImage,
    prompt: string,
    apiKey: string
  ): { url: string; headers: Record<string, string>; body: string };
  textFromResponse(payload: unknown): string;
}

const GEMINI_BASE = 'https://generativelanguage.googleapis.com/v1beta/models';

/**
 * Auth is the `x-goog-api-key` header, which is what Google's Gemini API reference documents, so
 * the key never lands in a URL, a referrer or a proxy log. `?key=` is the older alternative and is
 * deliberately not used.
 */
export const GEMMA_PROVIDER: VisionProvider = {
  id: PHOTO_SCAN_PROVIDER_ID,
  label: 'Gemma 4 (Google AI Studio)',
  defaultModel: PHOTO_SCAN_DEFAULT_MODEL,
  keyUrl: 'https://aistudio.google.com/apikey',
  docsUrl: 'https://gemma.ai/deployment/gemini-api/',
  buildRequest(model, image, prompt, apiKey) {
    return {
      url: `${GEMINI_BASE}/${encodeURIComponent(model)}:generateContent`,
      headers: {
        'Content-Type': 'application/json',
        'x-goog-api-key': apiKey
      },
      body: JSON.stringify({
        contents: [
          {
            role: 'user',
            parts: [
              { inline_data: { mime_type: image.mimeType, data: image.base64 } },
              { text: prompt }
            ]
          }
        ],
        // Recognition only: a short, factual answer. Thinking costs quota and buys nothing here.
        generationConfig: {
          temperature: 0.2,
          maxOutputTokens: 1024,
          thinkingConfig: { thinkingLevel: 'minimal' }
        }
      })
    };
  },
  textFromResponse(payload) {
    const candidates = (payload as { candidates?: unknown })?.candidates;
    if (!Array.isArray(candidates) || candidates.length === 0) return '';
    const parts = (candidates[0] as { content?: { parts?: unknown } })?.content?.parts;
    if (!Array.isArray(parts)) return '';
    return parts
      .map((p) => (typeof (p as { text?: unknown })?.text === 'string' ? (p as { text: string }).text : ''))
      .join('\n')
      .trim();
  }
};

export const VISION_PROVIDERS: Record<string, VisionProvider> = {
  [GEMMA_PROVIDER.id]: GEMMA_PROVIDER
};

export function getVisionProvider(id: string | undefined): VisionProvider {
  return VISION_PROVIDERS[id ?? PHOTO_SCAN_PROVIDER_ID] ?? GEMMA_PROVIDER;
}

export const RECOGNITION_PROMPT = [
  'You are looking at a photo of food. Identify every distinct food and drink you can see.',
  'For each one, estimate the portion actually shown, in grams.',
  'Use the everyday Indian name for the dish when it is Indian (for example "masala dosa",',
  '"sambar", "paneer butter masala", "curd rice", "chapati"). Keep names short and singular.',
  'If you can see how many pieces there are, put the count in the name, for example "2 idli".',
  'Do not describe the photo. Do not give advice. Do not add notes.',
  'Reply with JSON only, no prose and no markdown fences, as an array of objects with exactly',
  'these keys: name (string), grams (number), confidence (number 0 to 1).',
  'If the photo shows no food at all, reply with [].',
  'Example: [{"name":"masala dosa","grams":180,"confidence":0.8},{"name":"sambar","grams":120,"confidence":0.6}]'
].join(' ');

export interface RecognisedFood {
  name: string;
  grams: number;
  confidence?: number;
  /** The model's own macros for the portion it named, used only when nothing in the table matches. */
  modelMacros?: Macros;
}

export interface Macros {
  kcal: number;
  protein: number;
  carbs: number;
  fat: number;
  fiber: number;
}

export type ScanSource = 'library' | 'custom' | 'estimate';

export interface ScanItem {
  key: string;
  /** What the model called it. */
  name: string;
  grams: number;
  source: ScanSource;
  foodId?: string;
  /** The food name to show: the matched table entry, or the model's name for an estimate. */
  displayName: string;
  macros: Macros;
  confidence?: number;
  included: boolean;
}

export class PhotoScanError extends Error {
  code: 'no-key' | 'auth' | 'rate' | 'network' | 'bad-response' | 'no-food';
  constructor(code: PhotoScanError['code'], message: string) {
    super(message);
    this.name = 'PhotoScanError';
    this.code = code;
  }
}

const MAX_ITEMS = 12;
const MAX_GRAMS = 2000;

function num(value: unknown): number | null {
  if (typeof value === 'number' && Number.isFinite(value)) return value;
  if (typeof value === 'string') {
    const cleaned = value.replace(/[^0-9.\-]/g, '');
    if (!cleaned) return null;
    const parsed = Number(cleaned);
    if (Number.isFinite(parsed)) return parsed;
  }
  return null;
}

function cleanName(value: unknown): string {
  if (typeof value !== 'string') return '';
  return value.replace(/\s+/g, ' ').trim().slice(0, 80);
}

function macrosFrom(raw: Record<string, unknown>): Macros | undefined {
  const kcal = num(raw.kcal ?? raw.calories ?? raw.energy);
  const protein = num(raw.protein ?? raw.protein_g);
  const carbs = num(raw.carbs ?? raw.carbohydrate ?? raw.carbs_g);
  const fat = num(raw.fat ?? raw.fat_g);
  const fiber = num(raw.fiber ?? raw.fiber_g);
  if (kcal === null && protein === null && carbs === null && fat === null) return undefined;
  const safe = (v: number | null) => (v !== null && v >= 0 && v < 5000 ? Math.round(v * 10) / 10 : 0);
  const p = safe(protein);
  const c = safe(carbs);
  const f = safe(fat);
  return {
    kcal: Math.round(kcal !== null && kcal >= 0 && kcal < 20000 ? kcal : p * 4 + c * 4 + f * 9),
    protein: p,
    carbs: c,
    fat: f,
    fiber: safe(fiber)
  };
}

/** Pulls the first JSON array (or `{items: [...]}`) out of whatever the model wrapped it in. */
function extractJsonArray(text: string): unknown[] | null {
  const trimmed = text.trim().replace(/^```(?:json)?/i, '').replace(/```$/, '').trim();
  const attempts: string[] = [trimmed];
  const arrayStart = trimmed.indexOf('[');
  const arrayEnd = trimmed.lastIndexOf(']');
  if (arrayStart >= 0 && arrayEnd > arrayStart) attempts.push(trimmed.slice(arrayStart, arrayEnd + 1));
  const objectStart = trimmed.indexOf('{');
  const objectEnd = trimmed.lastIndexOf('}');
  if (objectStart >= 0 && objectEnd > objectStart) {
    attempts.push(trimmed.slice(objectStart, objectEnd + 1));
    attempts.push(`[${trimmed.slice(objectStart, objectEnd + 1)}]`);
  }
  for (const attempt of attempts) {
    try {
      const parsed: unknown = JSON.parse(attempt);
      if (Array.isArray(parsed)) return parsed;
      if (parsed && typeof parsed === 'object') {
        const obj = parsed as Record<string, unknown>;
        for (const key of ['items', 'foods', 'results', 'food']) {
          if (Array.isArray(obj[key])) return obj[key] as unknown[];
        }
      }
    } catch {
      // try the next shape
    }
  }
  return null;
}

/**
 * Turns the model's reply into foods we can work with. Anything unusable is dropped rather than
 * guessed at; a reply with nothing usable throws, so the screen can say the photo could not be
 * read instead of showing an empty list.
 */
export function parseRecognition(text: string): RecognisedFood[] {
  const raw = extractJsonArray(text);
  if (!raw) {
    throw new PhotoScanError('bad-response', 'The model replied with something that is not a list of foods.');
  }
  const items: RecognisedFood[] = [];
  for (const entry of raw) {
    if (!entry || typeof entry !== 'object') continue;
    const record = entry as Record<string, unknown>;
    const name = cleanName(record.name ?? record.food ?? record.label);
    if (!name) continue;
    const gramsRaw = num(record.grams ?? record.gram ?? record.weight ?? record.portion_g);
    const grams = Math.round(Math.min(MAX_GRAMS, Math.max(1, gramsRaw ?? 100)));
    const confidenceRaw = num(record.confidence);
    const item: RecognisedFood = { name, grams };
    if (confidenceRaw !== null) {
      item.confidence = Math.min(1, Math.max(0, Math.round(confidenceRaw * 100) / 100));
    }
    const macros = macrosFrom(record);
    if (macros) item.modelMacros = macros;
    items.push(item);
    if (items.length >= MAX_ITEMS) break;
  }
  if (items.length === 0) {
    throw new PhotoScanError('no-food', 'No food was recognised in that photo.');
  }
  return items;
}

const STOPWORDS = new Set([
  'a', 'an', 'and', 'with', 'of', 'the', 'one', 'two', 'three', 'piece', 'pieces', 'pcs', 'pc',
  'cup', 'bowl', 'plate', 'serving', 'servings', 'small', 'medium', 'large', 'hot', 'fresh',
  'homemade', 'home', 'made', 'style', 'some', 'few'
]);

function normaliseText(text: string): string {
  return text
    .toLowerCase()
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

/** Words that say nothing about which food it is. Numbers go too: the portion is a separate field. */
function tokens(text: string): string[] {
  return normaliseText(text)
    .split(' ')
    .filter((t) => t.length > 0 && !STOPWORDS.has(t) && !/^\d+$/.test(t));
}

/**
 * A food answers to its name, its aliases, and whatever sits inside brackets in either:
 * "Curd Rice (Thayir Sadam)" answers to "curd rice" and to "thayir sadam".
 */
function foodKeys(food: FoodItem): string[] {
  const keys: string[] = [];
  for (const raw of [food.name, ...(food.aliases ?? [])]) {
    const whole = normaliseText(raw);
    if (whole) keys.push(whole);
    for (const match of raw.matchAll(/\(([^)]*)\)/g)) {
      const inner = normaliseText(match[1]);
      if (inner) keys.push(inner);
    }
  }
  return keys;
}

/** True when `needle` appears as an unbroken run inside `haystack`. */
function containsRun(haystack: string[], needle: string[]): number {
  if (needle.length === 0 || needle.length > haystack.length) return -1;
  for (let start = 0; start + needle.length <= haystack.length; start += 1) {
    let hit = true;
    for (let i = 0; i < needle.length; i += 1) {
      if (haystack[start + i] !== needle[i]) {
        hit = false;
        break;
      }
    }
    if (hit) return start;
  }
  return -1;
}

/**
 * Matching rule, in order, first hit wins:
 *   1. the recognised name equals a food name, alias or bracketed alias exactly, after normalising
 *      case and punctuation ("thayir sadam" -> "Curd Rice (Thayir Sadam)");
 *   2. the recognised name equals a food's headline: its name up to the first bracket, slash or
 *      comma, so "idli" -> "Idli (Steamed)" and "chapati" -> "Chapati / Phulka (...)";
 *   3. the recognised words appear as an unbroken run inside a food's name or alias, and one clear
 *      winner beats every other food on fewest extra words, then shortest name. A tie means the
 *      name is ambiguous ("dosa" alone), and an ambiguous name is treated as no match.
 * Otherwise there is no match and the item stays a model estimate. Erring towards "no match" is
 * deliberate: a wrong match would put the wrong macros in the log with no warning on the row, and
 * the review screen lets the person point the row at the right table entry in one tap.
 */
function compareScores(a: [number, number, number], b: [number, number, number]): number {
  for (let i = 0; i < a.length; i += 1) {
    if (a[i] !== b[i]) return a[i] - b[i];
  }
  return 0;
}

/** Every word of a name, stopwords kept: used for position, where "plate idli" must not become "idli". */
function words(text: string): string[] {
  return normaliseText(text)
    .split(' ')
    .filter((t) => t.length > 0 && !/^\d+$/.test(t));
}

/** The dish's own headline: "Idli (Steamed)" -> "idli", "Chapati / Phulka" -> "chapati". */
function headline(food: FoodItem): string {
  return normaliseText(food.name.split(/[(/,]/)[0]);
}

export function findFoodForName(name: string, foods: FoodItem[]): FoodItem | null {
  const full = normaliseText(name);
  const nameTokens = tokens(name);
  if (!full || nameTokens.length === 0) return null;

  let exact: FoodItem | null = null;
  for (const food of foods) {
    for (const key of foodKeys(food)) {
      if (key === full) {
        if (!exact || (food.isCustom && !exact.isCustom)) exact = food;
      }
    }
  }
  if (exact) return exact;

  const bare = nameTokens.join(' ');
  const headlineMatches = foods.filter((food) => {
    const head = headline(food);
    return head.length > 0 && (head === full || head === bare);
  });
  if (headlineMatches.length === 1) return headlineMatches[0];
  if (headlineMatches.length > 1) {
    const custom = headlineMatches.filter((f) => f.isCustom);
    return custom.length === 1 ? custom[0] : null;
  }

  const longest = Math.max(...nameTokens.map((t) => t.length));
  if (longest < 4) return null;

  const scored: Array<{ food: FoodItem; score: [number, number, number] }> = [];
  for (const food of foods) {
    let best: [number, number, number] | null = null;
    for (const key of foodKeys(food)) {
      const keyWords = words(key);
      const start = containsRun(keyWords, nameTokens);
      if (start < 0) continue;
      const score: [number, number, number] = [keyWords.length - nameTokens.length, key.length, start];
      if (!best || compareScores(score, best) < 0) best = score;
    }
    if (best) scored.push({ food, score: best });
  }
  if (scored.length === 0) return null;
  scored.sort((a, b) => compareScores(a.score, b.score));
  if (scored.length > 1 && compareScores(scored[0].score, scored[1].score) === 0) return null;
  return scored[0].food;
}

function estimateMacros(recognised: RecognisedFood): Macros {
  const m = recognised.modelMacros;
  if (!m) return { kcal: 0, protein: 0, carbs: 0, fat: 0, fiber: 0 };
  return m;
}

/**
 * Builds the review list. A matched food's numbers come from the table, always; the model's own
 * numbers are only used for items nothing matched, and those are marked `estimate`.
 */
export function matchRecognisedFoods(recognised: RecognisedFood[], foods: FoodItem[]): ScanItem[] {
  return recognised.map((item, index) => {
    const food = findFoodForName(item.name, foods);
    const base: ScanItem = {
      key: `scan_${index}`,
      name: item.name,
      grams: item.grams,
      source: 'estimate',
      displayName: item.name,
      macros: estimateMacros(item),
      included: true
    };
    if (item.confidence !== undefined) base.confidence = item.confidence;
    if (!food) return base;
    return {
      ...base,
      source: food.isCustom ? 'custom' : 'library',
      foodId: food.id,
      displayName: food.name,
      macros: scaleMacrosByGrams(food, item.grams, 'standard')
    };
  });
}

/** Recomputes one row after the person edits the portion or swaps in a food from the table. */
export function recomputeItem(item: ScanItem, foods: FoodItem[], grams?: number): ScanItem {
  const nextGrams = Math.round(Math.min(MAX_GRAMS, Math.max(1, grams ?? item.grams)));
  const food = item.foodId ? foods.find((f) => f.id === item.foodId) : null;
  if (!food) {
    // An estimate has no per-100g base, so scale the model's numbers by the portion ratio.
    const ratio = item.grams > 0 ? nextGrams / item.grams : 1;
    const scale = (v: number) => Math.round(v * ratio * 10) / 10;
    return {
      ...item,
      grams: nextGrams,
      macros: {
        kcal: Math.round(item.macros.kcal * ratio),
        protein: scale(item.macros.protein),
        carbs: scale(item.macros.carbs),
        fat: scale(item.macros.fat),
        fiber: scale(item.macros.fiber)
      }
    };
  }
  return {
    ...item,
    grams: nextGrams,
    source: food.isCustom ? 'custom' : 'library',
    displayName: food.name,
    macros: scaleMacrosByGrams(food, nextGrams, 'standard')
  };
}

/** Swaps an unmatched row onto a food the person picked from their own table. */
export function attachFood(item: ScanItem, food: FoodItem): ScanItem {
  return {
    ...item,
    foodId: food.id,
    displayName: food.name,
    source: food.isCustom ? 'custom' : 'library',
    macros: scaleMacrosByGrams(food, item.grams, 'standard')
  };
}

export function scanTotals(items: ScanItem[]): Macros {
  return items
    .filter((i) => i.included)
    .reduce<Macros>(
      (acc, item) => ({
        kcal: acc.kcal + item.macros.kcal,
        protein: acc.protein + item.macros.protein,
        carbs: acc.carbs + item.macros.carbs,
        fat: acc.fat + item.macros.fat,
        fiber: acc.fiber + item.macros.fiber
      }),
      { kcal: 0, protein: 0, carbs: 0, fat: 0, fiber: 0 }
    );
}

/**
 * The only path from a photo to a log entry, and it is called from the review screen's confirm
 * button, never from the scan itself. Matched foods log as a normal quantity of that table entry
 * so editing the entry later behaves like any other; estimates log as a one-off `photo_estimate`.
 */
export function buildPhotoLogEntries(
  items: ScanItem[],
  foods: FoodItem[],
  date: string,
  hour: number
): Omit<LogEntry, 'id' | 'createdAt'>[] {
  const prepStyle: PrepStyle = 'standard';
  const entries: Omit<LogEntry, 'id' | 'createdAt'>[] = [];
  for (const item of items) {
    if (!item.included || item.grams <= 0) continue;
    const food = item.foodId ? foods.find((f) => f.id === item.foodId) : null;
    if (food && food.gramsPerUnit > 0) {
      const quantity = Math.round((item.grams / food.gramsPerUnit) * 100) / 100;
      const macros = scaleMacrosByGrams(food, item.grams, prepStyle);
      entries.push({
        date,
        hour,
        foodId: food.id,
        name: food.name,
        unitLabel: food.unitLabel,
        quantity,
        prepStyle,
        ...macros
      });
      continue;
    }
    entries.push({
      date,
      hour,
      foodId: 'photo_estimate',
      name: item.displayName,
      unitLabel: `${item.grams}g`,
      quantity: 1,
      prepStyle,
      ...item.macros
    });
  }
  return entries;
}

interface RecogniseOptions {
  image: VisionImage;
  apiKey: string;
  model?: string;
  provider?: VisionProvider;
  signal?: AbortSignal;
  fetchImpl?: typeof fetch;
}

/** Sends one photo to the provider and returns the foods it named. Nothing is stored. */
export async function recognisePhoto(options: RecogniseOptions): Promise<{
  items: RecognisedFood[];
  model: string;
  providerId: string;
}> {
  const key = options.apiKey.trim();
  if (!key) {
    throw new PhotoScanError('no-key', 'Add your own API key in Settings first.');
  }
  const provider = options.provider ?? GEMMA_PROVIDER;
  const model = options.model?.trim() || provider.defaultModel;
  const doFetch = options.fetchImpl ?? fetch;
  const request = provider.buildRequest(model, options.image, RECOGNITION_PROMPT, key);

  let response: Response;
  try {
    response = await doFetch(request.url, {
      method: 'POST',
      headers: request.headers,
      body: request.body,
      signal: options.signal
    });
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') throw error;
    throw new PhotoScanError('network', 'Could not reach the model. Check your connection and try again.');
  }

  if (!response.ok) {
    if (response.status === 401 || response.status === 403) {
      throw new PhotoScanError('auth', 'Google rejected that API key. Check it in Settings.');
    }
    if (response.status === 429) {
      throw new PhotoScanError('rate', 'The model is rate limited right now. Wait a minute and try again.');
    }
    throw new PhotoScanError('bad-response', `The model returned an error (HTTP ${response.status}).`);
  }

  let payload: unknown;
  try {
    payload = await response.json();
  } catch {
    throw new PhotoScanError('bad-response', 'The model returned something that was not JSON.');
  }

  const text = provider.textFromResponse(payload);
  if (!text) {
    throw new PhotoScanError('no-food', 'No food was recognised in that photo.');
  }
  return { items: parseRecognition(text), model, providerId: provider.id };
}
