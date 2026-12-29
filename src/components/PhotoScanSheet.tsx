import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import type { AppSettings, FoodItem, LogEntry } from '../types';
import { searchFoods } from '../engine/search';
import {
  PHOTO_SCAN_DEFAULT_MODEL,
  PhotoScanError,
  attachFood,
  buildPhotoLogEntries,
  matchRecognisedFoods,
  recognisePhoto,
  recomputeItem,
  scanTotals,
  type ScanItem
} from '../engine/photoScan';
import { IconArrowLeft, IconCamera, IconCheck, IconClose, IconSearch } from './Icons';
import { fmt } from './ui';
import { usePresence } from './motion';
import { toast } from './Toast';

interface Props {
  isOpen: boolean;
  /** Closes just this sheet. */
  onClose: () => void;
  /** Called after the items are logged, so the caller can close the log sheet too. */
  onLogged: () => void;
  allFoods: FoodItem[];
  settings: AppSettings;
  /** The user's own key, read from the device. Never leaves the app except as a request header. */
  apiKey: string;
  onSaveKey: (key: string) => Promise<void>;
  selectedDate: string;
  hour: number;
  onLogItems: (entries: Omit<LogEntry, 'id' | 'createdAt'>[]) => Promise<void>;
}

type Phase = 'idle' | 'reading' | 'review';

interface PreparedImage {
  base64: string;
  mimeType: string;
  previewUrl: string;
  label: string;
}

const MAX_UPLOAD_BYTES = 20 * 1024 * 1024;
const MAX_EDGE = 1024;

/** Shrinks the photo in the browser before it is sent: one API call instead of a 4 MB upload. */
async function prepareImage(file: File): Promise<PreparedImage> {
  if (file.size > MAX_UPLOAD_BYTES) {
    throw new Error('That photo is too big (over 20 MB). Take a smaller one.');
  }
  const fallback = async (): Promise<PreparedImage> => {
    const dataUrl = await new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result ?? ''));
      reader.onerror = () => reject(new Error('That file could not be read.'));
      reader.readAsDataURL(file);
    });
    const base64 = dataUrl.slice(dataUrl.indexOf(',') + 1);
    return {
      base64,
      mimeType: file.type || 'image/jpeg',
      previewUrl: dataUrl,
      label: file.name
    };
  };

  if (typeof createImageBitmap !== 'function') return fallback();
  try {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, MAX_EDGE / Math.max(bitmap.width, bitmap.height));
    const width = Math.max(1, Math.round(bitmap.width * scale));
    const height = Math.max(1, Math.round(bitmap.height * scale));
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const context = canvas.getContext('2d');
    if (!context) {
      bitmap.close?.();
      return fallback();
    }
    context.drawImage(bitmap, 0, 0, width, height);
    bitmap.close?.();
    const dataUrl = canvas.toDataURL('image/jpeg', 0.82);
    return {
      base64: dataUrl.slice(dataUrl.indexOf(',') + 1),
      mimeType: 'image/jpeg',
      previewUrl: dataUrl,
      label: file.name
    };
  } catch {
    return fallback();
  }
}

function sourceLabel(item: ScanItem): string {
  if (item.source === 'library') return 'Your food table';
  if (item.source === 'custom') return 'Your own food';
  return 'Estimate';
}

export function PhotoScanSheet({
  isOpen,
  onClose,
  onLogged,
  allFoods,
  settings,
  apiKey,
  onSaveKey,
  selectedDate,
  hour,
  onLogItems
}: Props) {
  const [phase, setPhase] = useState<Phase>('idle');
  const [image, setImage] = useState<PreparedImage | null>(null);
  const [items, setItems] = useState<ScanItem[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [keyDraft, setKeyDraft] = useState('');
  const [keyBusy, setKeyBusy] = useState(false);
  const [editingKey, setEditingKey] = useState<string | null>(null);
  const [pickerQuery, setPickerQuery] = useState('');
  const [saving, setSaving] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const abortRef = useRef<AbortController | null>(null);

  useEffect(() => {
    if (!isOpen) {
      abortRef.current?.abort();
      abortRef.current = null;
      setPhase('idle');
      setImage(null);
      setItems([]);
      setError(null);
      setEditingKey(null);
      setPickerQuery('');
      setKeyDraft('');
      setSaving(false);
    }
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [isOpen, onClose]);

  const totals = useMemo(() => scanTotals(items), [items]);
  const presence = usePresence(isOpen, 220);
  const includedCount = items.filter((i) => i.included).length;
  const model = settings.photoScanModel?.trim() || PHOTO_SCAN_DEFAULT_MODEL;
  const pickerResults = useMemo(
    () => (pickerQuery.trim().length >= 2 ? searchFoods(allFoods, pickerQuery, 6) : []),
    [allFoods, pickerQuery]
  );

  if (!presence.mounted) return null;

  const handleFile = async (file: File | undefined) => {
    if (!file) return;
    setError(null);
    try {
      setImage(await prepareImage(file));
      setPhase('idle');
      setItems([]);
    } catch (e) {
      setError((e as Error).message);
    }
  };

  const handleRead = async () => {
    if (!image) return;
    setError(null);
    setPhase('reading');
    const controller = new AbortController();
    abortRef.current = controller;
    try {
      const result = await recognisePhoto({
        image: { base64: image.base64, mimeType: image.mimeType },
        apiKey,
        model,
        signal: controller.signal
      });
      setItems(matchRecognisedFoods(result.items, allFoods));
      setPhase('review');
    } catch (e) {
      if ((e as Error).name === 'AbortError') return;
      const message =
        e instanceof PhotoScanError
          ? e.message
          : 'Something went wrong reading that photo. Try again.';
      setError(message);
      setPhase('idle');
    } finally {
      abortRef.current = null;
    }
  };

  const handleSaveKey = async () => {
    const value = keyDraft.trim();
    if (!value) return;
    setKeyBusy(true);
    try {
      await onSaveKey(value);
      setKeyDraft('');
      setError(null);
    } finally {
      setKeyBusy(false);
    }
  };

  const updateItem = (key: string, next: ScanItem) => {
    setItems((prev) => prev.map((item) => (item.key === key ? next : item)));
  };

  const handleConfirm = async () => {
    const entries = buildPhotoLogEntries(items, allFoods, selectedDate, hour);
    if (entries.length === 0) return;
    setSaving(true);
    try {
      await onLogItems(entries);
      toast(`Logged ${entries.length} item${entries.length === 1 ? '' : 's'} from the photo`, {
        tone: 'success'
      });
      onLogged();
    } finally {
      setSaving(false);
    }
  };

  return (
    <div
      class={`fixed inset-0 z-[60] flex items-end sm:items-center justify-center bg-[var(--scrim)] backdrop-blur-[2px] ${presence.closing ? 'fade-closing' : 'animate-fade'}`}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Scan a photo"
        class={`w-full max-w-md bg-[var(--bg)] border border-[var(--border)] border-b-0 sm:border-b rounded-t-[var(--radius-sheet)] sm:rounded-[var(--radius-sheet)] max-h-[92%] flex flex-col overflow-hidden ${presence.closing ? 'sheet-closing' : 'animate-sheet'} shadow-[var(--shadow-sheet)]`}
      >
        <div class="sm:hidden flex justify-center pt-2.5 shrink-0">
          <span class="w-9 h-1 rounded-full bg-[var(--border-strong)]" />
        </div>

        <div class="px-4 py-2.5 flex items-center justify-between gap-2 shrink-0">
          <div class="flex items-center gap-2 min-w-0">
            <button onClick={onClose} class="icon-btn -ml-1.5" aria-label="Close">
              <IconClose size={18} />
            </button>
            <span class="t-headline truncate">Scan a photo</span>
          </div>
          <span class="t-caption shrink-0">{String(hour).padStart(2, '0')}:00</span>
        </div>

        <div class="flex-1 overflow-y-auto px-4 pb-6 space-y-4">
          {!apiKey ? (
            <div class="card p-4 space-y-3">
              <p class="t-body font-medium">This needs your own Google AI Studio key</p>
              <p class="t-sub">
                The photo is read by {model} through Google's Gemini API, using a key you own. The
                app has no key of its own and nothing is sent anywhere until you press read.
              </p>
              <input
                type="password"
                autocomplete="off"
                aria-label="Google AI Studio API key"
                placeholder="Paste your API key"
                value={keyDraft}
                onInput={(e) => setKeyDraft((e.target as HTMLInputElement).value)}
                class="field"
              />
              <div class="flex gap-2">
                <button
                  type="button"
                  onClick={() => void handleSaveKey()}
                  disabled={keyBusy || !keyDraft.trim()}
                  class="btn btn-primary btn-sm flex-1"
                >
                  {keyBusy ? 'Saving' : 'Save key on this device'}
                </button>
                <a
                  href="https://aistudio.google.com/apikey"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="btn btn-secondary btn-sm"
                >
                  Get a key
                </a>
              </div>
              <p class="t-caption text-[var(--text-muted)]">
                The key stays in this browser, is not written into backups, and is only ever sent
                to Google as the request header.
              </p>
            </div>
          ) : (
            <>
              <div class="card p-4 space-y-3">
                {image ? (
                  <div class="flex items-center gap-3">
                    <img
                      src={image.previewUrl}
                      alt="The photo you chose"
                      class="w-16 h-16 rounded-[10px] object-cover border border-[var(--border)]"
                    />
                    <div class="min-w-0 flex-1">
                      <p class="t-body font-medium truncate">{image.label || 'Photo'}</p>
                      <p class="t-caption">Sent once, not saved by the app.</p>
                    </div>
                    <button
                      type="button"
                      onClick={() => fileRef.current?.click()}
                      class="btn btn-ghost btn-sm shrink-0"
                    >
                      Change
                    </button>
                  </div>
                ) : (
                  <button
                    type="button"
                    onClick={() => fileRef.current?.click()}
                    class="w-full min-h-[96px] rounded-[14px] border border-dashed border-[var(--border-strong)] flex flex-col items-center justify-center gap-1.5 text-[var(--text-secondary)]"
                  >
                    <IconCamera size={22} />
                    <span class="t-body font-medium text-[var(--text-primary)]">
                      Take or choose a photo
                    </span>
                    <span class="t-caption">A plate, a thali, a packaged snack</span>
                  </button>
                )}
                <input
                  ref={fileRef}
                  type="file"
                  accept="image/*"
                  capture="environment"
                  class="hidden"
                  onChange={(e) => {
                    const input = e.target as HTMLInputElement;
                    void handleFile(input.files?.[0]);
                    input.value = '';
                  }}
                />

                {image && (
                  <button
                    type="button"
                    onClick={() => void handleRead()}
                    disabled={phase === 'reading'}
                    class="btn btn-primary btn-block"
                  >
                    {phase === 'reading' ? 'Reading the photo' : 'Read the photo'}
                  </button>
                )}
                {phase === 'reading' && (
                  <p class="t-caption text-center" aria-live="polite">
                    Sending the photo to {model} and reading the foods back.
                  </p>
                )}
              </div>

              {error && (
                <div
                  role="alert"
                  class="rounded-[14px] border border-[var(--border-strong)] bg-[var(--surface)] px-4 py-3 space-y-1"
                >
                  <p class="t-body">{error}</p>
                  <p class="t-caption text-[var(--text-muted)]">
                    Nothing was logged. You can try another photo.
                  </p>
                </div>
              )}

              {phase === 'review' && items.length > 0 && (
                <div class="space-y-2.5">
                  <div class="flex items-end justify-between gap-2">
                    <div>
                      <p class="eyebrow">Check before logging</p>
                      <p class="t-caption mt-0.5">
                        Numbers marked “Your food table” come from your own data. “Estimate” is the
                        model's guess.
                      </p>
                    </div>
                  </div>

                  {items.map((item) => (
                    <div
                      key={item.key}
                      class={`card p-3.5 space-y-2.5 ${item.included ? '' : 'opacity-55'}`}
                    >
                      <div class="flex items-start gap-2.5">
                        <button
                          type="button"
                          role="checkbox"
                          aria-checked={item.included}
                          aria-label={`Include ${item.displayName}`}
                          onClick={() => updateItem(item.key, { ...item, included: !item.included })}
                          class={`mt-0.5 w-6 h-6 shrink-0 rounded-[8px] border flex items-center justify-center transition-colors duration-150 ${
                            item.included
                              ? 'bg-[var(--accent)] border-[var(--accent)] text-[var(--accent-ink)]'
                              : 'border-[var(--border-strong)] text-transparent'
                          }`}
                        >
                          <IconCheck size={14} />
                        </button>
                        <div class="min-w-0 flex-1">
                          <p class="t-body font-medium truncate">{item.displayName}</p>
                          <div class="flex items-center gap-1.5 mt-1 min-w-0">
                            <span
                              class={`text-[10px] font-semibold px-1.5 py-0.5 rounded-md shrink-0 ${
                                item.source === 'estimate'
                                  ? 'bg-[var(--surface-raised)] text-[var(--text-muted)]'
                                  : 'bg-[var(--accent-soft)] text-[var(--accent)]'
                              }`}
                            >
                              {sourceLabel(item)}
                            </span>
                            {item.name !== item.displayName && (
                              <span class="t-caption truncate">read as “{item.name}”</span>
                            )}
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => {
                            setEditingKey(editingKey === item.key ? null : item.key);
                            setPickerQuery('');
                          }}
                          class="btn btn-ghost btn-sm shrink-0 px-2 text-[var(--accent)]"
                        >
                          {item.source === 'estimate' ? 'Match' : 'Change'}
                        </button>
                      </div>

                      <div class="flex items-center gap-2">
                        <div class="flex items-center gap-1.5">
                          <div class="w-[88px] shrink-0">
                            <input
                              type="number"
                              inputMode="numeric"
                              min="1"
                              step="10"
                              aria-label={`Grams of ${item.displayName}`}
                              value={String(item.grams)}
                              onInput={(e) => {
                                const value = Number((e.target as HTMLInputElement).value);
                                if (Number.isFinite(value) && value >= 1) {
                                  updateItem(item.key, recomputeItem(item, allFoods, value));
                                }
                              }}
                              class="field field-sm tabular-nums"
                            />
                          </div>
                          <span class="t-caption">g</span>
                        </div>
                        <div class="ml-auto text-right tabular-nums">
                          <p class="t-body font-semibold">{fmt(item.macros.kcal)} kcal</p>
                          <p class="t-caption">
                            {fmt(item.macros.protein, 1)}P {fmt(item.macros.fat, 1)}F{' '}
                            {fmt(item.macros.carbs, 1)}C
                          </p>
                        </div>
                      </div>

                      {editingKey === item.key && (
                        <div class="space-y-2 border-t border-[var(--border)] pt-2.5">
                          <div class="relative">
                            <input
                              type="text"
                              value={pickerQuery}
                              onInput={(e) => setPickerQuery((e.target as HTMLInputElement).value)}
                              placeholder="Search your food table"
                              aria-label={`Find a food for ${item.name}`}
                              class="field field-sm pl-9"
                            />
                            <IconSearch
                              size={14}
                              class="absolute left-3 top-1/2 -translate-y-1/2 text-[var(--text-muted)]"
                            />
                          </div>
                          {pickerResults.map((food) => (
                            <button
                              key={food.id}
                              type="button"
                              onClick={() => {
                                updateItem(item.key, attachFood(item, food));
                                setEditingKey(null);
                              }}
                              class="w-full text-left rounded-[10px] border border-[var(--border)] bg-[var(--surface)] px-3 py-2 flex items-center gap-2"
                            >
                              <span class="min-w-0 flex-1">
                                <span class="t-body truncate block">{food.name}</span>
                                <span class="t-caption block truncate">{food.unitLabel}</span>
                              </span>
                              <span class="t-caption tabular-nums shrink-0">{fmt(food.kcal)}</span>
                            </button>
                          ))}
                          {pickerQuery.trim().length >= 2 && pickerResults.length === 0 && (
                            <p class="t-caption">Nothing in your table matches that.</p>
                          )}
                        </div>
                      )}
                    </div>
                  ))}
                </div>
              )}

              {phase === 'idle' && items.length === 0 && !error && (
                <p class="t-caption text-[var(--text-muted)]">
                  The model only names the food and guesses the portion. Calories and macros come
                  from your food table wherever the name matches.
                </p>
              )}
            </>
          )}
        </div>

        {phase === 'review' && items.length > 0 && (
          <div class="shrink-0 border-t border-[var(--border)] bg-[var(--bg)]/95 px-4 py-3 space-y-1.5">
            <div class="flex items-center justify-between t-caption tabular-nums">
              <span>
                {includedCount} of {items.length} items
              </span>
              <span>
                {fmt(totals.kcal)} kcal · {fmt(totals.protein, 1)}P {fmt(totals.fat, 1)}F{' '}
                {fmt(totals.carbs, 1)}C
              </span>
            </div>
            <button
              type="button"
              onClick={() => void handleConfirm()}
              disabled={saving || includedCount === 0}
              class="btn btn-primary btn-block"
            >
              {saving ? 'Logging' : `Log ${includedCount} item${includedCount === 1 ? '' : 's'}`}
            </button>
            <button
              type="button"
              onClick={() => {
                setItems([]);
                setPhase('idle');
                setImage(null);
              }}
              class="btn btn-ghost btn-block btn-sm"
            >
              <IconArrowLeft size={14} />
              <span>Start over</span>
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
