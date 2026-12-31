import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import type { AppSettings, FoodCategory, FoodItem, LogEntry, PrepStyle, SavedRecipe } from '../types';
import { MessTools } from './MessTools';
import { COMBO_PRESETS } from '../data/combos';
import { getFrequentFoods, scaleMacros, searchFoods } from '../engine/search';
import { parseNutritionText } from '../engine/nutritionParser';
import { MIN_SEARCH_GAP_MS, lookupBarcode, normalizeBarcode, searchOpenFoodFacts } from '../engine/openFoodFacts';
import { BarcodeScanner, barcodeScanSupported } from './BarcodeScanner';
import { PhotoScanSheet } from './PhotoScanSheet';
import { formatHour } from '../engine/date';
import {
  IconArrowLeft,
  IconBarcode,
  IconCamera,
  IconChevronDown,
  IconChevronRight,
  IconClose,
  IconGlobe,
  IconPlus
} from './Icons';
import { Switch } from './Switch';
import { EmptyState, Skeleton, fmt } from './ui';
import { AnimatedNumber, usePresence } from './motion';
import { toast } from './Toast';

interface Props {
  settings: AppSettings;
  onUpdateSettings: (patch: Partial<AppSettings>) => void;
  isOpen: boolean;
  onClose: () => void;
  allFoods: FoodItem[];
  logs: LogEntry[];
  recipes: SavedRecipe[];
  selectedDate: string;
  initialHour: number;
  onLogItems: (entries: Omit<LogEntry, 'id' | 'createdAt'>[]) => Promise<void>;
  onAddCustomFood: (food: FoodItem) => void;
  onDeleteRecipe: (id: string) => void;
  photoScanKey: string;
  onSavePhotoScanKey: (key: string) => Promise<void>;
  /** Which tab the sheet opens on. The dashboard's "Edit menu" opens straight on the mess week. */
  initialTab?: 'search' | 'quick' | 'library' | 'mess';
}

const CATEGORIES: Array<{ id: 'all' | FoodCategory; label: string }> = [
  { id: 'all', label: 'All' },
  { id: 'south_breakfast', label: 'Breakfast' },
  { id: 'south_sides', label: 'Sides' },
  { id: 'rice_meals', label: 'Rice' },
  { id: 'pan_indian', label: 'Pan-Indian' },
  { id: 'fast_food', label: 'Fast food' },
  { id: 'snacks_beverages', label: 'Snacks' },
  { id: 'staples_protein', label: 'Protein' }
];

const TABS: Array<{ id: 'search' | 'mess' | 'library' | 'quick'; label: string }> = [
  { id: 'search', label: 'Search' },
  { id: 'mess', label: 'Mess menu' },
  { id: 'library', label: 'Combos' },
  { id: 'quick', label: 'Quick add' }
];

function FoodRow({ food, onSelect }: { food: FoodItem; onSelect: () => void }) {
  return (
    <button
      type="button"
      onClick={onSelect}
      class="w-full text-left rounded-[14px] border border-[var(--border)] bg-[var(--surface)] px-3.5 py-3 flex items-center gap-3 transition-colors duration-150 hover:border-[var(--border-strong)] hover:bg-[var(--surface-raised)]"
    >
      <span class="min-w-0 flex-1">
        <span class="flex items-center gap-1.5 min-w-0">
          <span class="t-body font-medium truncate">{food.name}</span>
          {food.estimated && (
            <span class="text-[10px] font-medium px-1.5 py-0.5 rounded-md bg-[var(--surface-raised)] text-[var(--text-muted)] shrink-0">
              est.
            </span>
          )}
          {food.imported?.provider === 'openfoodfacts' ? (
            <span class="text-[10px] font-semibold px-1.5 py-0.5 rounded-md bg-[var(--accent-soft)] text-[var(--accent)] shrink-0">
              OFF
            </span>
          ) : (
            food.isCustom && (
              <span class="text-[10px] font-semibold px-1.5 py-0.5 rounded-md bg-[var(--accent-soft)] text-[var(--accent)] shrink-0">
                Mine
              </span>
            )
          )}
        </span>
        <span class="t-caption block tabular-nums mt-0.5 truncate">
          {food.unitLabel} · {fmt(food.protein, 1)}P {fmt(food.fat, 1)}F {fmt(food.carbs, 1)}C
        </span>
      </span>
      <span class="shrink-0 text-right">
        <span class="t-body font-semibold tabular-nums block leading-tight">{fmt(food.kcal)}</span>
        <span class="text-[11px] text-[var(--text-muted)]">kcal</span>
      </span>
    </button>
  );
}

export function QuickLogModal({
  settings,
  onUpdateSettings,
  isOpen,
  onClose,
  allFoods,
  logs,
  recipes,
  selectedDate,
  initialHour,
  onLogItems,
  onAddCustomFood,
  onDeleteRecipe,
  photoScanKey,
  onSavePhotoScanKey,
  initialTab = 'search'
}: Props) {
  const [tab, setTab] = useState<'search' | 'quick' | 'library' | 'mess'>(initialTab);
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState<'all' | FoodCategory>('all');
  const [hour, setHour] = useState(initialHour);
  const [selectedFood, setSelectedFood] = useState<FoodItem | null>(null);
  const [portionMode, setPortionMode] = useState<'grams' | 'unit'>('grams');
  const [grams, setGrams] = useState(100);
  const [gramsInput, setGramsInput] = useState('100');
  const [quantity, setQuantity] = useState(1);
  const [quantityInput, setQuantityInput] = useState('1');
  const [prepStyle, setPrepStyle] = useState<PrepStyle>('standard');
  const [vpBox, setVpBox] = useState<{ top: number; height: number } | null>(null);
  const searchInputRef = useRef<HTMLInputElement>(null);
  const dialogRef = useRef<HTMLDivElement>(null);
  const openerRef = useRef<HTMLElement | null>(null);
  const wasOpenRef = useRef(false);
  // Kept mounted through its exit so closing the sheet is a movement, not a cut.
  const presence = usePresence(isOpen, 220);

  useEffect(() => {
    if (isOpen) setTab(initialTab);
  }, [isOpen, initialTab]);

  useEffect(() => {
    if (isOpen && !wasOpenRef.current) {
      openerRef.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    }
    if (!isOpen && wasOpenRef.current) {
      openerRef.current?.focus();
      openerRef.current = null;
    }
    wasOpenRef.current = isOpen;

    if (isOpen) {
      setTab('search');
      setScanOpen(false);
      setBarcodeOpen(false);
      setHour(initialHour);
      setSelectedFood(null);
      setPortionMode('grams');
      setGrams(100);
      setGramsInput('100');
      setQuantity(1);
      setQuantityInput('1');
      setPrepStyle('standard');
      setQaWords('');
      setQaName('');
      setQaNameManual(false);
      setQaUnit('1 serving');
      setQaGramsPerUnit('100');
      setQaKcal('');
      setQaP('');
      setQaF('');
      setQaC('');
      setSaveToLibrary(false);
      setQaError(null);
      setRemoteOn(false);
      setRemoteState('idle');
      setRemoteFoods([]);
      setRemoteError(null);
      setBarcodeOpen(false);
      setBarcodeText('');
      setBarcodeBusy(false);
      setBarcodeMsg(null);
      window.setTimeout(() => {
        if (window.matchMedia?.('(hover: hover) and (pointer: fine)').matches) {
          searchInputRef.current?.focus();
        } else {
          dialogRef.current?.focus();
        }
      }, 20);
    }
  }, [isOpen, initialHour]);

  useEffect(() => {
    if (!isOpen) {
      setVpBox(null);
      return;
    }
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const vv = window.visualViewport;
    const syncViewport = () => {
      if (vv) {
        setVpBox({ top: vv.offsetTop, height: vv.height });
      }
    };
    syncViewport();
    vv?.addEventListener('resize', syncViewport);
    vv?.addEventListener('scroll', syncViewport);
    return () => {
      document.body.style.overflow = prevOverflow;
      vv?.removeEventListener('resize', syncViewport);
      vv?.removeEventListener('scroll', syncViewport);
    };
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
        return;
      }
      if (e.key !== 'Tab' || !dialogRef.current) return;
      const focusables = Array.from(
        dialogRef.current.querySelectorAll<HTMLElement>(
          'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
        )
      ).filter((el) => el.offsetParent !== null);
      if (focusables.length === 0) return;
      const first = focusables[0];
      const last = focusables[focusables.length - 1];
      if (e.shiftKey) {
        if (document.activeElement === first || document.activeElement === dialogRef.current) {
          e.preventDefault();
          last.focus();
        }
      } else if (document.activeElement === last) {
        e.preventDefault();
        first.focus();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isOpen, onClose]);

  // Quick Add state
  const [qaWords, setQaWords] = useState('');
  const [qaName, setQaName] = useState('');
  const [qaNameManual, setQaNameManual] = useState(false);
  const [qaUnit, setQaUnit] = useState('1 serving');
  const [qaGramsPerUnit, setQaGramsPerUnit] = useState('100');
  const [qaKcal, setQaKcal] = useState('');
  const [qaP, setQaP] = useState('');
  const [qaF, setQaF] = useState('');
  const [qaC, setQaC] = useState('');
  const [saveToLibrary, setSaveToLibrary] = useState(false);
  const [qaError, setQaError] = useState<string | null>(null);
  const [addedToast, setAddedToast] = useState<string | null>(null);

  // Worldwide search (Open Food Facts). Off until the user asks for it, so nothing leaves the
  // device by default. Results are cached in memory for the session only.
  const [remoteOn, setRemoteOn] = useState(false);
  const [remoteState, setRemoteState] = useState<'idle' | 'loading' | 'error' | 'done'>('idle');
  const [remoteFoods, setRemoteFoods] = useState<FoodItem[]>([]);
  const [remoteError, setRemoteError] = useState<string | null>(null);
  const [barcodeOpen, setBarcodeOpen] = useState(false);
  const [scanOpen, setScanOpen] = useState(false);
  const [barcodeText, setBarcodeText] = useState('');
  const [barcodeBusy, setBarcodeBusy] = useState(false);
  const [barcodeMsg, setBarcodeMsg] = useState<string | null>(null);
  const remoteCacheRef = useRef(new Map<string, FoodItem[]>());
  const lastRemoteCallRef = useRef(0);
  const [remoteRetryKey, setRemoteRetryKey] = useState(0);

  const foodsById = useMemo(() => new Map(allFoods.map((f) => [f.id, f])), [allFoods]);
  const frequent = useMemo(() => {
    const base = getFrequentFoods(logs, foodsById, 8);
    return category === 'all' ? base : base.filter((f) => f.category === category);
  }, [logs, foodsById, category]);
  const filteredPool = useMemo(
    () => (category === 'all' ? allFoods : allFoods.filter((f) => f.category === category)),
    [allFoods, category]
  );
  const results = useMemo(() => searchFoods(filteredPool, query, 35), [filteredPool, query]);

  useEffect(() => {
    if (!isOpen || !remoteOn) {
      setRemoteState('idle');
      setRemoteFoods([]);
      setRemoteError(null);
      return;
    }
    const terms = query.trim();
    if (terms.length < 2) {
      setRemoteState('idle');
      setRemoteFoods([]);
      return;
    }
    const cacheKey = terms.toLowerCase();
    const cached = remoteCacheRef.current.get(cacheKey);
    if (cached) {
      setRemoteFoods(cached);
      setRemoteState('done');
      return;
    }

    setRemoteState('loading');
    setRemoteError(null);
    const controller = new AbortController();
    // Typing pauses first, then the rate gap Open Food Facts asks for.
    const wait = Math.max(500, MIN_SEARCH_GAP_MS - (Date.now() - lastRemoteCallRef.current));
    const timer = window.setTimeout(() => {
      lastRemoteCallRef.current = Date.now();
      searchOpenFoodFacts(terms, { signal: controller.signal })
        .then((foods) => {
          remoteCacheRef.current.set(cacheKey, foods);
          setRemoteFoods(foods);
          setRemoteState('done');
        })
        .catch((err: unknown) => {
          if (controller.signal.aborted) return;
          setRemoteFoods([]);
          setRemoteState('error');
          setRemoteError(
            err instanceof Error && /answered \d+/.test(err.message)
              ? 'Open Food Facts is busy right now. Try again in a moment.'
              : 'No connection to Open Food Facts. Your local foods still work offline.'
          );
        });
    }, wait);

    return () => {
      controller.abort();
      window.clearTimeout(timer);
    };
  }, [isOpen, remoteOn, query, remoteRetryKey]);

  const handleBarcodeLookup = async (raw: string) => {
    const code = normalizeBarcode(raw);
    if (!code) {
      setBarcodeMsg('Enter the 8 to 14 digits printed under the barcode.');
      return;
    }
    setBarcodeBusy(true);
    setBarcodeMsg(null);
    try {
      const food = await lookupBarcode(code);
      if (food) {
        setBarcodeOpen(false);
        setBarcodeText('');
        selectFoodItem(food);
      } else {
        setBarcodeMsg('Open Food Facts has no product with that barcode. Quick add still works.');
      }
    } catch {
      setBarcodeMsg('No connection to Open Food Facts. Your local foods still work offline.');
    } finally {
      setBarcodeBusy(false);
    }
  };

  if (!presence.mounted) return null;

  const DISCRETE_UNIT_RE =
    /\b(scoop|egg|eggs|piece|pieces|slice|slices|cup|glass|pack|biscuit|biscuits|sandwich|idli|dosa|roti|paratha|vada|samosa|chapati|banana|burger|pizza|pie|roll|wrap|nuggets|fries|wings|puff|bar|can)\b/i;

  const selectFoodItem = (food: FoodItem) => {
    const baseGrams = food.gramsPerUnit || 100;
    const preferUnit = DISCRETE_UNIT_RE.test(food.unitLabel);
    setSelectedFood(food);
    setPortionMode(preferUnit ? 'unit' : 'grams');
    setGrams(baseGrams);
    setGramsInput(String(baseGrams));
    setQuantity(1);
    setQuantityInput('1');
    setPrepStyle('standard');
  };

  const effectiveQuantity =
    selectedFood && portionMode === 'grams'
      ? grams / (selectedFood.gramsPerUnit || 100)
      : quantity;

  const handleAddSelected = async (keepOpen = false) => {
    if (!selectedFood) return;
    // A food from Open Food Facts is kept in the local library, so it works offline from now on
    // and the log entry's foodId resolves in future searches and frequent lists.
    if (selectedFood.imported?.provider === 'openfoodfacts') {
      onAddCustomFood(selectedFood);
    }
    const m = scaleMacros(selectedFood, effectiveQuantity, prepStyle);
    const displayLabel = portionMode === 'grams' ? `${grams}g` : selectedFood.unitLabel;
    const displayQty = portionMode === 'grams' ? 1 : quantity;
    await onLogItems([
      {
        date: selectedDate,
        hour,
        foodId: selectedFood.id,
        name: selectedFood.name,
        unitLabel: displayLabel,
        quantity: displayQty,
        prepStyle,
        ...m
      }
    ]);
    const loggedName = selectedFood.name;
    if (!keepOpen) {
      toast(`Logged ${loggedName} · ${fmt(m.kcal)} kcal`, { tone: 'success' });
    }
    setSelectedFood(null);
    setQuantity(1);
    setPrepStyle('standard');
    if (keepOpen) {
      setAddedToast(`Added ${loggedName} (${m.kcal} kcal)`);
      window.setTimeout(() => setAddedToast(null), 2500);
    } else {
      onClose();
    }
  };

  const handleAddExtraGhee = () => {
    const ghee = foodsById.get('st_ghee');
    if (!ghee) return;
    onLogItems([
      {
        date: selectedDate,
        hour,
        foodId: ghee.id,
        name: '+ 1 tsp Ghee / Oil',
        unitLabel: ghee.unitLabel,
        quantity: 1,
        prepStyle: 'standard',
        kcal: ghee.kcal,
        protein: ghee.protein,
        carbs: ghee.carbs,
        fat: ghee.fat
      }
    ]);
  };

  const handleLogCombo = async (
    name: string,
    items: Array<{ foodId: string; quantity: number; prepStyle: PrepStyle }>
  ) => {
    const gid = `grp_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
    const entries: Omit<LogEntry, 'id' | 'createdAt'>[] = [];
    for (const item of items) {
      const f = foodsById.get(item.foodId);
      if (!f) continue;
      const m = scaleMacros(f, item.quantity, item.prepStyle);
      entries.push({
        date: selectedDate,
        hour,
        groupId: gid,
        groupName: name,
        foodId: f.id,
        name: f.name,
        unitLabel: f.unitLabel,
        quantity: item.quantity,
        prepStyle: item.prepStyle,
        ...m
      });
    }
    if (entries.length > 0) {
      await onLogItems(entries);
      toast(`Logged ${name} · ${entries.length} item${entries.length === 1 ? '' : 's'}`, {
        tone: 'success'
      });
      onClose();
    }
  };

  const handleQaWordsInput = (val: string) => {
    setQaWords(val);
    setQaError(null);
    const parsed = parseNutritionText(val);
    if (parsed.kcal !== undefined) setQaKcal(String(parsed.kcal));
    if (parsed.protein !== undefined) setQaP(String(parsed.protein));
    if (parsed.fat !== undefined) setQaF(String(parsed.fat));
    if (parsed.carbs !== undefined) setQaC(String(parsed.carbs));
    if (parsed.name && !qaNameManual) setQaName(parsed.name);
    if (parsed.gramsPerUnit !== undefined) setQaGramsPerUnit(String(parsed.gramsPerUnit));
    if (parsed.unitLabel) setQaUnit(parsed.unitLabel);
  };

  const resetQuickAdd = () => {
    setQaWords('');
    setQaName('');
    setQaNameManual(false);
    setQaUnit('1 serving');
    setQaGramsPerUnit('100');
    setQaKcal('');
    setQaP('');
    setQaF('');
    setQaC('');
    setQaError(null);
  };

  const buildQuickValues = () => {
    const kcal = Number(qaKcal) || 0;
    const protein = Number(qaP) || 0;
    const fat = Number(qaF) || 0;
    const carbs = Number(qaC) || 0;
    const hasValues = kcal > 0 || protein > 0 || fat > 0 || carbs > 0;
    const computedKcal = kcal > 0 ? Math.round(kcal) : Math.round(protein * 4 + carbs * 4 + fat * 9);
    const unitLabel = qaUnit.trim() || '1 serving';
    const gramsPerUnit = Math.max(1, Number(qaGramsPerUnit) || 100);
    return { hasValues, computedKcal, protein, fat, carbs, unitLabel, gramsPerUnit };
  };

  const saveQuickToLibrary = (vals: ReturnType<typeof buildQuickValues>): FoodItem => {
    const food: FoodItem = {
      id: `custom_${Date.now()}`,
      name: qaName.trim(),
      category: 'pan_indian',
      unitLabel: vals.unitLabel,
      gramsPerUnit: vals.gramsPerUnit,
      kcal: vals.computedKcal,
      protein: vals.protein,
      fat: vals.fat,
      carbs: vals.carbs,
      isCustom: true
    };
    onAddCustomFood(food);
    return food;
  };

  const handleQuickAddSubmit = async (e: Event) => {
    e.preventDefault();
    const vals = buildQuickValues();
    if (!vals.hasValues) {
      setQaError('Enter calories or at least one macro');
      return;
    }
    setQaError(null);
    const savedFood = saveToLibrary && qaName.trim() ? saveQuickToLibrary(vals) : null;
    await onLogItems([
      {
        date: selectedDate,
        hour,
        foodId: savedFood ? savedFood.id : 'quick_add',
        name: savedFood ? savedFood.name : qaName.trim() || 'Quick Add',
        unitLabel: savedFood ? savedFood.unitLabel : vals.unitLabel,
        quantity: 1,
        prepStyle: 'standard',
        kcal: vals.computedKcal,
        protein: vals.protein,
        fat: vals.fat,
        carbs: vals.carbs
      }
    ]);
    resetQuickAdd();
    toast('Logged to your day', { tone: 'success' });
    onClose();
  };

  const preview = selectedFood ? scaleMacros(selectedFood, effectiveQuantity, prepStyle) : null;
  const showWorldwideFirst = remoteOn && query.trim().length >= 2;

  const worldwideBlock = (
    <div class="space-y-2">
      <div class="flex items-center justify-between gap-2">
        <p class="eyebrow">Worldwide · Open Food Facts</p>
        <span class="text-[11px] text-[var(--text-muted)]">no account</span>
      </div>
      {remoteState === 'loading' && (
        <div class="space-y-2" aria-busy="true">
          <Skeleton class="h-[62px] w-full" />
          <Skeleton class="h-[62px] w-full" />
        </div>
      )}
      {remoteState === 'error' && (
        <div class="rounded-[14px] border border-[var(--border)] bg-[var(--surface)] px-4 py-3 space-y-2">
          <p class="t-sub">{remoteError}</p>
          <button
            type="button"
            onClick={() => setRemoteRetryKey((k) => k + 1)}
            class="btn btn-secondary btn-sm"
          >
            Try again
          </button>
        </div>
      )}
      {remoteState === 'done' && remoteFoods.length === 0 && (
        <p class="t-sub">Nothing matched “{query.trim()}” in Open Food Facts either.</p>
      )}
      {remoteFoods.map((f) => (
        <FoodRow key={f.id} food={f} onSelect={() => selectFoodItem(f)} />
      ))}
      {query.trim().length < 2 && (
        <p class="t-sub">Type at least two letters to search worldwide.</p>
      )}
    </div>
  );

  return (
    <div
      class={`fixed inset-x-0 top-0 bottom-0 z-50 flex items-end sm:items-center justify-center bg-[var(--scrim)] backdrop-blur-[2px] ${presence.closing ? 'fade-closing' : 'animate-fade'}`}
      style={
        vpBox ? { top: `${vpBox.top}px`, height: `${vpBox.height}px`, bottom: 'auto' } : undefined
      }
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div
        ref={dialogRef}
        tabIndex={-1}
        role="dialog"
        aria-modal="true"
        aria-label="Log food"
        class={`w-full max-w-md bg-[var(--bg)] border border-[var(--border)] border-b-0 sm:border-b rounded-t-[var(--radius-sheet)] sm:rounded-[var(--radius-sheet)] max-h-[92%] flex flex-col overflow-hidden ${presence.closing ? 'sheet-closing' : 'animate-sheet'} shadow-[var(--shadow-sheet)] focus:outline-none`}
      >
        {/* iOS sheet grabber */}
        <div class="sm:hidden flex justify-center pt-2.5 shrink-0">
          <span class="w-9 h-1 rounded-full bg-[var(--border-strong)]" />
        </div>

        {/* Top bar */}
        <div class="px-4 py-2.5 flex items-center justify-between gap-2 shrink-0">
          <div class="flex items-center gap-2 min-w-0">
            <button onClick={onClose} class="icon-btn -ml-1.5" aria-label="Close">
              <IconClose size={18} />
            </button>
            <span class="t-headline truncate">Log food</span>
          </div>
          <div class="relative shrink-0">
            <select
              aria-label="Meal hour"
              value={hour}
              onChange={(e) => setHour(Number((e.target as HTMLSelectElement).value))}
              class="appearance-none h-9 pl-3 pr-8 rounded-[10px] bg-[var(--surface)] border border-[var(--border)] text-[13px] font-medium text-[var(--text-primary)]"
            >
              {Array.from({ length: 24 }, (_, h) => (
                <option key={h} value={h}>
                  {formatHour(h)}
                </option>
              ))}
            </select>
            <IconChevronDown
              size={14}
              class="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 text-[var(--text-muted)]"
            />
          </div>
        </div>

        {/* Tabs */}
        <div class="px-4 pb-3 shrink-0">
          <div class="seg seg-compact" role="group" aria-label="How to add food">
            {TABS.map((t) => (
              <button
                key={t.id}
                type="button"
                aria-pressed={tab === t.id}
                onClick={() => setTab(t.id)}
              >
                {t.label}
              </button>
            ))}
          </div>
        </div>

        {/* Selected food detail */}
        {selectedFood && preview ? (
          <>
            <div class="flex-1 overflow-y-auto px-4 pb-4 space-y-4">
              <button
                onClick={() => setSelectedFood(null)}
                class="btn btn-ghost btn-sm -ml-2 text-[var(--text-secondary)]"
              >
                <IconArrowLeft size={14} />
                <span>Back to search</span>
              </button>

              <div>
                <h2 class="t-title">{selectedFood.name}</h2>
                <p class="t-sub mt-1">Base serving: {selectedFood.unitLabel}</p>
                {selectedFood.source && (
                  <p class="t-caption mt-1.5 text-[var(--text-muted)]">Source: {selectedFood.source}</p>
                )}
                {selectedFood.notes && (
                  <p class="t-caption mt-1.5 text-[var(--text-muted)]">{selectedFood.notes}</p>
                )}
              </div>

              <div class="card p-4 space-y-3">
                <div class="seg" role="group" aria-label="Portion mode">
                  {(
                    [
                      ['grams', 'Grams'],
                      ['unit', 'Units']
                    ] as const
                  ).map(([mode, label]) => (
                    <button
                      key={mode}
                      type="button"
                      aria-pressed={portionMode === mode}
                      onClick={() => setPortionMode(mode)}
                    >
                      {label}
                    </button>
                  ))}
                </div>

                <div class="flex flex-wrap gap-1.5">
                  {(portionMode === 'grams' ? [50, 100, 150, 200, 250] : [0.5, 1, 1.5, 2, 3]).map(
                    (v) => {
                      const active = portionMode === 'grams' ? grams === v : quantity === v;
                      return (
                        <button
                          key={v}
                          type="button"
                          aria-pressed={active}
                          onClick={() => {
                            if (portionMode === 'grams') {
                              setGrams(v);
                              setGramsInput(String(v));
                            } else {
                              setQuantity(v);
                              setQuantityInput(String(v));
                            }
                          }}
                          class="chip h-8 min-h-0 px-2.5 tabular-nums"
                        >
                          {portionMode === 'grams' ? `${v}g` : `${v}×`}
                        </button>
                      );
                    }
                  )}
                </div>

                {portionMode === 'grams' ? (
                  <input
                    type="number"
                    inputMode="decimal"
                    step="5"
                    min="1"
                    aria-label="Portion in grams"
                    value={gramsInput}
                    onInput={(e) => {
                      const raw = (e.target as HTMLInputElement).value;
                      setGramsInput(raw);
                      const n = Number(raw);
                      if (raw !== '' && !Number.isNaN(n) && n >= 1) setGrams(n);
                    }}
                    onBlur={() => {
                      const n = Number(gramsInput);
                      const clamped = gramsInput === '' || Number.isNaN(n) ? grams : Math.max(1, n);
                      setGrams(clamped);
                      setGramsInput(String(clamped));
                    }}
                    class="field"
                  />
                ) : (
                  <input
                    type="number"
                    inputMode="decimal"
                    step="0.25"
                    min="0.25"
                    aria-label="Number of servings"
                    value={quantityInput}
                    onInput={(e) => {
                      const raw = (e.target as HTMLInputElement).value;
                      setQuantityInput(raw);
                      const n = Number(raw);
                      if (raw !== '' && !Number.isNaN(n) && n >= 0.25) setQuantity(n);
                    }}
                    onBlur={() => {
                      const n = Number(quantityInput);
                      const clamped =
                        quantityInput === '' || Number.isNaN(n) ? quantity : Math.max(0.25, n);
                      setQuantity(clamped);
                      setQuantityInput(String(clamped));
                    }}
                    class="field"
                  />
                )}
              </div>

              {selectedFood.prepScalable && (
                <div class="card p-4 space-y-2.5">
                  <p class="t-caption">Cooking style · oil and ghee</p>
                  <div class="seg" role="group" aria-label="Cooking style">
                    {(
                      [
                        ['home', 'Home'],
                        ['standard', 'Standard'],
                        ['restaurant', 'Hotel']
                      ] as const
                    ).map(([val, label]) => (
                      <button
                        key={val}
                        type="button"
                        aria-pressed={prepStyle === val}
                        onClick={() => setPrepStyle(val)}
                      >
                        {label}
                      </button>
                    ))}
                  </div>
                  <p class="t-caption text-[var(--text-muted)]">
                    {prepStyle === 'home'
                      ? 'Less oil than standard, as cooked at home.'
                      : prepStyle === 'restaurant'
                        ? 'Restaurant or hotel style, with extra ghee.'
                        : 'The default portion in the food table.'}
                  </p>
                </div>
              )}

              <div class="grid grid-cols-4 gap-2 card p-4 text-center">
                {[
                  { v: preview.kcal, d: 0, s: '', l: 'kcal', c: 'var(--text-primary)' },
                  { v: preview.protein, d: 1, s: 'g', l: 'Protein', c: 'var(--macro-protein)' },
                  { v: preview.fat, d: 1, s: 'g', l: 'Fat', c: 'var(--macro-fat)' },
                  { v: preview.carbs, d: 1, s: 'g', l: 'Carbs', c: 'var(--macro-carbs)' }
                ].map((m) => (
                  <div key={m.l}>
                    <p class="t-headline tabular-nums" style={{ color: m.c }}>
                      <AnimatedNumber value={m.v} digits={m.d} suffix={m.s} />
                    </p>
                    <p class="eyebrow-sm mt-0.5">{m.l}</p>
                  </div>
                ))}
              </div>
            </div>

            <div class="shrink-0 border-t border-[var(--border)] bg-[var(--bg)]/95 px-4 py-3 space-y-2">
              <button
                onClick={() => handleAddSelected(false)}
                class="btn btn-primary btn-block"
              >
                Log <AnimatedNumber value={preview.kcal} /> kcal
              </button>
              <div class="flex gap-2">
                <button onClick={() => handleAddSelected(true)} class="btn btn-secondary flex-1">
                  Add and keep open
                </button>
                {selectedFood.prepScalable && (
                  <button onClick={handleAddExtraGhee} class="btn btn-secondary shrink-0">
                    +1 tsp ghee
                  </button>
                )}
              </div>
            </div>
          </>
        ) : (
          <>
            {addedToast && (
              <div class="mx-4 mb-2 rounded-[12px] border border-[var(--border-strong)] bg-[var(--surface-raised)] px-3 py-2 t-caption text-[var(--accent)] shrink-0">
                {addedToast}
              </div>
            )}

            {tab === 'mess' && (
              <MessTools
                foods={allFoods}
                settings={settings}
                onUpdateSettings={onUpdateSettings}
                selectedDate={selectedDate}
                hour={hour}
                onLogItems={onLogItems}
                onClose={onClose}
              />
            )}

            {tab === 'search' && (
              <div class="flex-1 flex flex-col min-h-0">
                <div class="px-4 pb-3 space-y-2.5 shrink-0 border-b border-[var(--border)]">
                  <div class="relative">
                    <input
                      ref={searchInputRef}
                      type="text"
                      value={query}
                      onInput={(e) => setQuery((e.target as HTMLInputElement).value)}
                      placeholder="Search foods, macros, or brands"
                      class="field pr-[50px]"
                    />
                    <button
                      type="button"
                      onClick={() => setRemoteOn((v) => !v)}
                      aria-pressed={remoteOn}
                      aria-label="Search worldwide"
                      title="Search worldwide (Open Food Facts)"
                      class={`absolute right-1 top-1 w-11 h-11 rounded-[10px] flex items-center justify-center transition-colors duration-150 ${
                        remoteOn
                          ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                          : 'text-[var(--text-muted)] hover:text-[var(--text-primary)]'
                      }`}
                    >
                      <IconGlobe size={18} />
                    </button>
                  </div>

                  <div class="flex items-center gap-1.5 overflow-x-auto no-scrollbar -mx-4 px-4">
                    <button
                      type="button"
                      onClick={() => {
                        setBarcodeOpen((v) => !v);
                        setBarcodeMsg(null);
                      }}
                      aria-pressed={barcodeOpen}
                      class="chip shrink-0"
                    >
                      <IconBarcode size={14} />
                      <span>Barcode</span>
                    </button>
                    {settings.photoScanEnabled && (
                      <button
                        type="button"
                        onClick={() => setScanOpen(true)}
                        class="chip shrink-0"
                      >
                        <IconCamera size={14} />
                        <span>Scan photo</span>
                      </button>
                    )}
                    <span class="w-px h-5 bg-[var(--border)] shrink-0" />
                    {CATEGORIES.map((c) => (
                      <button
                        key={c.id}
                        type="button"
                        aria-pressed={category === c.id}
                        onClick={() => setCategory(c.id)}
                        class="chip shrink-0"
                      >
                        {c.label}
                      </button>
                    ))}
                  </div>

                  {barcodeOpen && (
                    <div class="space-y-2 rounded-[14px] border border-[var(--border)] bg-[var(--surface)] p-3">
                      {barcodeScanSupported() && (
                        <BarcodeScanner
                          onDetect={(code) => void handleBarcodeLookup(code)}
                          onClose={() => setBarcodeOpen(false)}
                        />
                      )}
                      <div class="flex gap-1.5">
                        <input
                          type="text"
                          inputMode="numeric"
                          value={barcodeText}
                          onInput={(e) => setBarcodeText((e.target as HTMLInputElement).value)}
                          placeholder="Barcode number"
                          aria-label="Barcode number"
                          class="field field-sm flex-1 min-w-0"
                        />
                        <button
                          type="button"
                          disabled={barcodeBusy || !barcodeText.trim()}
                          onClick={() => void handleBarcodeLookup(barcodeText)}
                          class="btn btn-primary btn-sm shrink-0"
                        >
                          {barcodeBusy ? 'Looking up' : 'Look up'}
                        </button>
                      </div>
                      {barcodeMsg && <p class="t-caption">{barcodeMsg}</p>}
                    </div>
                  )}
                </div>

                <div class="px-4 py-3 flex-1 overflow-y-auto space-y-4">
                  {showWorldwideFirst && worldwideBlock}

                  {!query && frequent.length > 0 && (
                    <div class="space-y-2">
                      <p class="eyebrow">Recent and frequent</p>
                      {frequent.map((f) => (
                        <FoodRow key={`freq_${f.id}`} food={f} onSelect={() => selectFoodItem(f)} />
                      ))}
                    </div>
                  )}

                  {results.length > 0 && (
                    <div class="space-y-2">
                      <p class="eyebrow">
                        {query ? `Your library · ${results.length}` : 'Food library'}
                      </p>
                      {results
                        .filter((f) => query || !frequent.some((fq) => fq.id === f.id))
                        .map((f) => (
                          <FoodRow key={f.id} food={f} onSelect={() => selectFoodItem(f)} />
                        ))}
                    </div>
                  )}

                  {!showWorldwideFirst && remoteOn && worldwideBlock}

                  {results.length === 0 && !(remoteOn && query.trim().length >= 2) && (
                    <EmptyState
                      title={`No match for “${query.trim()}”`}
                      body="Nothing in your library. Add it once with Quick add, or search the worldwide database if you are online."
                      action={
                        <div class="flex flex-wrap gap-2">
                          <button
                            type="button"
                            onClick={() => {
                              setQaName(query.trim());
                              setQaNameManual(true);
                              setSaveToLibrary(true);
                              setTab('quick');
                            }}
                            class="btn btn-primary btn-sm"
                          >
                            Quick add “{query.trim()}”
                          </button>
                          {!remoteOn && (
                            <button
                              type="button"
                              onClick={() => setRemoteOn(true)}
                              class="btn btn-secondary btn-sm"
                            >
                              Search worldwide
                            </button>
                          )}
                        </div>
                      }
                    />
                  )}
                </div>
              </div>
            )}

            {tab === 'library' && (
              <div class="px-4 py-3 flex-1 overflow-y-auto space-y-4">
                <div class="space-y-2">
                  <p class="eyebrow">One-tap combos</p>
                  {COMBO_PRESETS.map((c) => {
                    const totals = c.items.reduce(
                      (acc, item) => {
                        const f = foodsById.get(item.foodId);
                        if (!f) return acc;
                        const m = scaleMacros(f, item.quantity, item.prepStyle);
                        return {
                          kcal: acc.kcal + m.kcal,
                          p: acc.p + m.protein,
                          f: acc.f + m.fat,
                          c: acc.c + m.carbs
                        };
                      },
                      { kcal: 0, p: 0, f: 0, c: 0 }
                    );
                    return (
                      <button
                        key={c.id}
                        onClick={() => handleLogCombo(c.name, c.items)}
                        class="w-full text-left rounded-[14px] border border-[var(--border)] bg-[var(--surface)] p-3.5 flex items-center justify-between gap-3 transition-colors duration-150 hover:border-[var(--border-strong)] hover:bg-[var(--surface-raised)]"
                      >
                        <span class="min-w-0">
                          <span class="t-body font-medium block">{c.name}</span>
                          <span class="t-caption block mt-0.5">{c.subtitle}</span>
                          <span class="t-caption block tabular-nums mt-1 text-[var(--text-muted)]">
                            {Math.round(totals.p)}P {Math.round(totals.f)}F {Math.round(totals.c)}C
                          </span>
                        </span>
                        <span class="text-right shrink-0">
                          <span class="t-body font-semibold tabular-nums block">
                            {fmt(totals.kcal)}
                          </span>
                          <span class="text-[11px] text-[var(--text-muted)]">kcal</span>
                        </span>
                      </button>
                    );
                  })}
                </div>

                <div class="space-y-2">
                  <p class="eyebrow">Your saved recipes</p>
                  {recipes.length === 0 ? (
                    <EmptyState
                      title="No saved recipes yet"
                      body="Log a meal, then open it and tap Save as recipe to reuse the whole plate in one tap."
                    />
                  ) : (
                    recipes.map((r) => (
                      <div
                        key={r.id}
                        class="w-full rounded-[14px] border border-[var(--border)] bg-[var(--surface)] p-3.5 flex items-center justify-between gap-2"
                      >
                        <button
                          onClick={() => handleLogCombo(r.name, r.items)}
                          class="flex-1 text-left min-w-0"
                        >
                          <span class="t-body font-medium block truncate">{r.name}</span>
                          <span class="t-caption block">
                            {r.items.length} {r.items.length === 1 ? 'item' : 'items'}
                          </span>
                        </button>
                        <button
                          onClick={() => onDeleteRecipe(r.id)}
                          class="icon-btn w-10 h-10 hover:text-[var(--danger)]"
                          aria-label={`Delete recipe ${r.name}`}
                        >
                          <IconClose size={15} />
                        </button>
                      </div>
                    ))
                  )}
                </div>
              </div>
            )}

            {tab === 'quick' && (
              <form onSubmit={handleQuickAddSubmit} class="flex-1 flex flex-col min-h-0">
                <div class="px-4 py-3 flex-1 overflow-y-auto space-y-3.5">
                  <div>
                    <label class="label" for="qa-words">
                      Add with words
                    </label>
                    <textarea
                      id="qa-words"
                      rows={2}
                      value={qaWords}
                      onInput={(e) => handleQaWordsInput((e.target as HTMLTextAreaElement).value)}
                      placeholder="e.g. 165 calories, 31 g protein, 4 g fat, 0 g carbs"
                      class="field h-auto py-2.5 resize-none leading-relaxed"
                    />
                    <p class="t-caption mt-1 text-[var(--text-muted)]">
                      Calories, protein, fat and carbs are picked out automatically.
                    </p>
                  </div>

                  <div>
                    <label class="label" for="qa-name">
                      Meal or food name
                    </label>
                    <input
                      id="qa-name"
                      type="text"
                      value={qaName}
                      onInput={(e) => {
                        const v = (e.target as HTMLInputElement).value;
                        setQaName(v);
                        setQaNameManual(v.trim().length > 0);
                      }}
                      placeholder="e.g. Chicken breast, Home dinner"
                      class="field"
                    />
                  </div>

                  <div class="grid grid-cols-2 gap-2.5">
                    {[
                      { id: 'qa-kcal', label: 'Calories (kcal)', value: qaKcal, set: setQaKcal, step: '1', ph: 'e.g. 350' },
                      { id: 'qa-p', label: 'Protein (g)', value: qaP, set: setQaP, step: '0.1', ph: '0' },
                      { id: 'qa-f', label: 'Fat (g)', value: qaF, set: setQaF, step: '0.1', ph: '0' },
                      { id: 'qa-c', label: 'Carbs (g)', value: qaC, set: setQaC, step: '0.1', ph: '0' }
                    ].map((f) => (
                      <div key={f.id}>
                        <label class="label" for={f.id}>
                          {f.label}
                        </label>
                        <input
                          id={f.id}
                          type="number"
                          step={f.step}
                          inputMode="decimal"
                          placeholder={f.ph}
                          value={f.value}
                          onInput={(e) => f.set((e.target as HTMLInputElement).value)}
                          class="field"
                        />
                      </div>
                    ))}
                  </div>

                  <div class="card-flat p-3.5">
                    <Switch
                      checked={saveToLibrary}
                      onChange={setSaveToLibrary}
                      label="Save this to My Foods"
                    />
                    {saveToLibrary && (
                      <div class="grid grid-cols-3 gap-2 mt-2.5">
                        <div class="col-span-2">
                          <label class="label" for="qa-unit">
                            Serving label
                          </label>
                          <input
                            id="qa-unit"
                            type="text"
                            value={qaUnit}
                            onInput={(e) => setQaUnit((e.target as HTMLInputElement).value)}
                            placeholder="1 serving"
                            class="field field-sm"
                          />
                        </div>
                        <div>
                          <label class="label" for="qa-grams">
                            Grams
                          </label>
                          <input
                            id="qa-grams"
                            type="number"
                            min="1"
                            inputMode="numeric"
                            value={qaGramsPerUnit}
                            onInput={(e) => setQaGramsPerUnit((e.target as HTMLInputElement).value)}
                            placeholder="100"
                            class="field field-sm"
                          />
                        </div>
                      </div>
                    )}
                  </div>

                  {qaError && <p class="t-caption text-[var(--danger)]">{qaError}</p>}
                </div>

                {(() => {
                  const hasAnyMacro =
                    Number(qaKcal) > 0 || Number(qaP) > 0 || Number(qaF) > 0 || Number(qaC) > 0;
                  return (
                    <div class="shrink-0 border-t border-[var(--border)] px-4 py-3">
                      <button type="submit" disabled={!hasAnyMacro} class="btn btn-primary btn-block">
                        {saveToLibrary && qaName.trim() ? 'Save and add to log' : 'Add to log'}
                      </button>
                    </div>
                  );
                })()}
              </form>
            )}
          </>
        )}
      </div>

      <PhotoScanSheet
        isOpen={scanOpen}
        onClose={() => setScanOpen(false)}
        onLogged={() => {
          setScanOpen(false);
          onClose();
        }}
        allFoods={allFoods}
        settings={settings}
        apiKey={photoScanKey}
        onSaveKey={onSavePhotoScanKey}
        selectedDate={selectedDate}
        hour={hour}
        onLogItems={onLogItems}
      />
    </div>
  );
}
