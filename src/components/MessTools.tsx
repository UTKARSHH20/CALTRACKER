import { useMemo, useState } from 'preact/hooks';
import type { AppSettings, FoodItem, LogEntry } from '../types';
import { scaleMacros } from '../engine/search';
import { proteinCost } from '../engine/mess';

interface Props {
  mode: 'mess' | 'prices';
  foods: FoodItem[];
  settings: AppSettings;
  onUpdateSettings: (patch: Partial<AppSettings>) => void;
  selectedDate: string;
  hour: number;
  onLogItems: (entries: Omit<LogEntry, 'id' | 'createdAt'>[]) => Promise<void>;
  onClose: () => void;
}


export function MessTools({ mode, foods, settings, onUpdateSettings, selectedDate, hour, onLogItems, onClose }: Props) {
  const [date, setDate] = useState(selectedDate);
  const [query, setQuery] = useState('');
  const [checked, setChecked] = useState<string[]>([]);
  const weekday = new Date(date + 'T12:00:00').getDay();
  const menu = settings.messMenu?.[String(weekday)] ?? [];
  const prices = useMemo(() => ({
    ...Object.fromEntries(foods.filter(f => f.defaultPricePer100g !== undefined).map(f => [f.id, f.defaultPricePer100g!])),
    ...settings.foodPricesPer100g
  }), [foods, settings.foodPricesPer100g]);
  const byId = useMemo(() => new Map(foods.map(f => [f.id, f])), [foods]);
  const matches = useMemo(() => {
    const q = query.trim().toLowerCase();
    return foods.filter(f => !q || [f.name, ...(f.aliases ?? [])].join(' ').toLowerCase().includes(q));
  }, [foods, query]);
  const ranked = useMemo(() => [...matches].sort((a, b) =>
    (proteinCost(a, prices[a.id]) ?? Infinity) - (proteinCost(b, prices[b.id]) ?? Infinity) || a.name.localeCompare(b.name)
  ), [matches, prices]);
  const saveMenu = (ids: string[]) => onUpdateSettings({ messMenu: { ...settings.messMenu, [String(weekday)]: ids } });
  const logSelected = async () => {
    const entries = menu.filter(id => checked.includes(id)).flatMap(id => {
      const f = byId.get(id);
      if (!f) return [];
      return [{ date, hour, foodId: f.id, name: f.name, unitLabel: f.unitLabel, quantity: 1,
        prepStyle: 'standard' as const, ...scaleMacros(f, 1, 'standard') }];
    });
    if (entries.length) { await onLogItems(entries); onClose(); }
  };
  const savePrice = (id: string, value: string) => {
    const next = { ...settings.foodPricesPer100g };
    if (!value.trim()) next[id] = null;
    else {
      const n = Number(value);
      if (!Number.isFinite(n) || n < 0) return;
      next[id] = n;
    }
    onUpdateSettings({ foodPricesPer100g: next });
  };
  if (mode === 'prices') return (
    <section class="mess-tools p-4 overflow-y-auto space-y-3">
      <h2>Cheapest protein</h2>
      <p>Edit the supplied prices or enter your local price in ? per 100 g. Foods with prices are ranked by ? per gram of protein. For liquid pack prices, the imported ranking uses the CSV?s volume as an approximate weight.</p>
      <input aria-label="Search prices" placeholder="Find a food" value={query} onInput={e => setQuery(e.currentTarget.value)} />
      <div class="space-y-2">
        {ranked.map(f => {
          const cost = proteinCost(f, prices[f.id]);
          return <div class="mess-row" key={f.id}>
            <div class="min-w-0"><strong>{f.name}</strong><small>{cost === null ? 'Price unavailable' : '?' + cost.toFixed(2) + ' / g protein'}</small></div>
            <label class="price-input">? / 100g<input type="number" min="0" step="any" defaultValue={prices[f.id] ?? ''} onBlur={e => savePrice(f.id, e.currentTarget.value)} aria-label={'Price per 100g for ' + f.name} /></label>
          </div>;
        })}
      </div>
    </section>
  );
  return (
    <section class="mess-tools p-4 overflow-y-auto space-y-3">
      <h2>Mess menu</h2>
      <p>Choose a date and tick the dishes served. Each selected dish is logged once using its standard portion.</p>
      <input aria-label="Mess date" type="date" value={date} onChange={e => { if (e.currentTarget.value) { setDate(e.currentTarget.value); setChecked([]); } }} />
      <div class="space-y-2">
        {menu.map(id => {
          const f = byId.get(id);
          if (!f) return null;
          return <div class="mess-row" key={id}>
            <label class="flex items-center gap-3"><input type="checkbox" checked={checked.includes(id)} onChange={e => { const selected = e.currentTarget.checked; setChecked(prev => selected ? [...prev, id] : prev.filter(x => x !== id)); }} />
              <span><strong>{f.name}</strong><small>{f.unitLabel} ? {f.kcal} kcal</small></span>
            </label>
            <button type="button" onClick={() => { saveMenu(menu.filter(x => x !== id)); setChecked(prev => prev.filter(x => x !== id)); }}>Remove</button>
          </div>;
        })}
      </div>
      <button type="button" class="mess-action" disabled={!checked.length} onClick={logSelected}>Log selected portions</button>
      <details>
        <summary>Edit weekday menu</summary>
        <div class="space-y-2 mt-3">
          <input placeholder="Find a dish to add" aria-label="Find a menu dish" value={query} onInput={e => setQuery(e.currentTarget.value)} />
          {matches.filter(f => !menu.includes(f.id)).slice(0, 20).map(f => <button class="mess-row w-full" key={f.id} type="button" onClick={() => saveMenu([...menu, f.id])}><span>{f.name}</span><span>Add +</span></button>)}
        </div>
      </details>
    </section>
  );
}
