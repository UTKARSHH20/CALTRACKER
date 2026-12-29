import { useMemo, useState } from 'preact/hooks';
import type { AppSettings, FoodItem, LogEntry } from '../types';
import { scaleMacros } from '../engine/search';

interface Props {
  foods: FoodItem[];
  settings: AppSettings;
  onUpdateSettings: (patch: Partial<AppSettings>) => void;
  selectedDate: string;
  hour: number;
  onLogItems: (entries: Omit<LogEntry, 'id' | 'createdAt'>[]) => Promise<void>;
  onClose: () => void;
}


export function MessTools({ foods, settings, onUpdateSettings, selectedDate, hour, onLogItems, onClose }: Props) {
  const [date, setDate] = useState(selectedDate);
  const [query, setQuery] = useState('');
  const [checked, setChecked] = useState<string[]>([]);
  // Monday = 0, the same convention the Android app stores, so a menu means the same day on both.
  const weekday = (new Date(date + 'T12:00:00').getDay() + 6) % 7;
  const menu = settings.messMenu?.[String(weekday)] ?? [];
  const byId = useMemo(() => new Map(foods.map(f => [f.id, f])), [foods]);
  const matches = useMemo(() => {
    const q = query.trim().toLowerCase();
    return foods.filter(f => !q || [f.name, ...(f.aliases ?? [])].join(' ').toLowerCase().includes(q));
  }, [foods, query]);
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
              <span><strong>{f.name}</strong><small>{f.unitLabel} · {f.kcal} kcal</small></span>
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
