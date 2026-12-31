import { useMemo, useState } from 'preact/hooks';
import type { AppSettings, FoodItem, LogEntry } from '../types';
import { scaleMacros } from '../engine/search';
import { foodIdsForDishes, messDishesFor } from '../data/messWeek';
import { IconChevronDown, IconPlus } from './Icons';
import { EmptyState, fmt } from './ui';

interface Props {
  foods: FoodItem[];
  settings: AppSettings;
  onUpdateSettings: (patch: Partial<AppSettings>) => void;
  selectedDate: string;
  hour: number;
  onLogItems: (entries: Omit<LogEntry, 'id' | 'createdAt'>[]) => Promise<void>;
  onClose: () => void;
}

const WEEKDAY_NAMES = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];

export function MessTools({
  foods,
  settings,
  onUpdateSettings,
  selectedDate,
  hour,
  onLogItems,
  onClose
}: Props) {
  const [date, setDate] = useState(selectedDate);
  const [query, setQuery] = useState('');
  const [checked, setChecked] = useState<string[]>([]);
  const [editing, setEditing] = useState(false);
  // Monday = 0, the same convention the Android app stores, so a menu means the same day on both.
  const weekday = (new Date(date + 'T12:00:00').getDay() + 6) % 7;
  const menu = settings.messMenu?.[String(weekday)] ?? [];
  // A visitor who has never saved a menu still gets the week the app has for that day, ready to
  // tick, instead of an empty sheet.
  const sharedDay = useMemo(() => messDishesFor(weekday), [weekday]);
  const sharedForDay = useMemo(() => foodIdsForDishes(sharedDay, foods), [sharedDay, foods]);
  const byId = useMemo(() => new Map(foods.map((f) => [f.id, f])), [foods]);
  const matches = useMemo(() => {
    const q = query.trim().toLowerCase();
    return foods.filter(
      (f) => !q || [f.name, ...(f.aliases ?? [])].join(' ').toLowerCase().includes(q)
    );
  }, [foods, query]);

  const saveMenu = (ids: string[]) =>
    onUpdateSettings({ messMenu: { ...settings.messMenu, [String(weekday)]: ids } });

  const selectedFoods = menu
    .filter((id) => checked.includes(id))
    .map((id) => byId.get(id))
    .filter((f): f is FoodItem => Boolean(f));
  const selectedKcal = selectedFoods.reduce((sum, f) => sum + f.kcal, 0);

  const logSelected = async () => {
    const entries = selectedFoods.map((f) => ({
      date,
      hour,
      foodId: f.id,
      name: f.name,
      unitLabel: f.unitLabel,
      quantity: 1,
      prepStyle: 'standard' as const,
      ...scaleMacros(f, 1, 'standard')
    }));
    if (entries.length) {
      await onLogItems(entries);
      onClose();
    }
  };

  return (
    <div class="flex-1 min-h-0 flex flex-col">
      <div class="px-5 pt-4 pb-3 space-y-3 shrink-0">
        <div>
          <h2 class="t-title">Mess menu</h2>
          <p class="t-sub mt-1">
            {WEEKDAY_NAMES[weekday]}&apos;s menu. Tick what was served and each dish is logged once at
            its standard portion.
          </p>
        </div>
        <input
          aria-label="Mess date"
          type="date"
          value={date}
          onChange={(e) => {
            if (e.currentTarget.value) {
              setDate(e.currentTarget.value);
              setChecked([]);
            }
          }}
          class="field field-sm max-w-[190px]"
        />
      </div>

      <div class="flex-1 overflow-y-auto px-5 pb-4 space-y-2">
        {menu.length === 0 ? (
          <EmptyState
            title={
              sharedForDay.ids.length > 0
                ? `${WEEKDAY_NAMES[weekday]}'s mess menu is ready to load`
                : `No dishes saved for ${WEEKDAY_NAMES[weekday]}`
            }
            body={
              sharedForDay.ids.length > 0
                ? `${sharedForDay.ids.length} dish${sharedForDay.ids.length === 1 ? '' : 'es'} the app already knows for this day${
                    sharedForDay.unmatched.length > 0
                      ? `, plus ${sharedForDay.unmatched.length} it could not match to a food (${sharedForDay.unmatched
                          .slice(0, 3)
                          .join(', ')}${sharedForDay.unmatched.length > 3 ? '…' : ''})`
                      : ''
                  }. Load it, then tick what was served.`
                : 'Add the dishes your mess usually serves on this weekday once, then logging lunch takes two taps.'
            }
            action={
              sharedForDay.ids.length > 0 ? (
                <div class="flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    class="btn btn-primary btn-sm"
                    onClick={() => saveMenu(sharedForDay.ids)}
                  >
                    Load {WEEKDAY_NAMES[weekday]}&apos;s menu
                  </button>
                  <button type="button" class="btn btn-secondary btn-sm" onClick={() => setEditing(true)}>
                    <IconPlus size={14} />
                    <span>Add dishes</span>
                  </button>
                </div>
              ) : (
                <button type="button" class="btn btn-secondary btn-sm" onClick={() => setEditing(true)}>
                  <IconPlus size={14} />
                  <span>Add dishes</span>
                </button>
              )
            }
          />
        ) : (
          menu.map((id) => {
            const f = byId.get(id);
            if (!f) return null;
            const isChecked = checked.includes(id);
            return (
              <div
                key={id}
                class={`flex items-center justify-between gap-3 rounded-[14px] border px-3.5 py-3 transition-colors duration-150 ${
                  isChecked
                    ? 'border-[var(--accent-line)] bg-[var(--accent-soft)]'
                    : 'border-[var(--border)] bg-[var(--surface)]'
                }`}
              >
                <label class="flex items-center gap-3 min-w-0 flex-1 cursor-pointer">
                  <span class="relative shrink-0 inline-flex">
                    <input
                      type="checkbox"
                      checked={isChecked}
                      onChange={(e) => {
                        const selected = e.currentTarget.checked;
                        setChecked((prev) =>
                          selected ? [...prev, id] : prev.filter((x) => x !== id)
                        );
                      }}
                      class="peer appearance-none w-[22px] h-[22px] rounded-[7px] border border-[var(--border-strong)] bg-[var(--surface-sunken)] checked:bg-[var(--accent)] checked:border-[var(--accent)] transition-colors duration-150 cursor-pointer"
                    />
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 12 12"
                      width="12"
                      height="12"
                      fill="none"
                      stroke="var(--accent-ink)"
                      stroke-width="2.2"
                      stroke-linecap="round"
                      stroke-linejoin="round"
                      class="pointer-events-none absolute inset-0 m-auto opacity-0 peer-checked:opacity-100"
                    >
                      <path d="M2.5 6.5l2.5 2.5 4.5-5" />
                    </svg>
                  </span>
                  <span class="min-w-0">
                    <span class="t-body font-medium block truncate">{f.name}</span>
                    <span class="t-caption block tabular-nums">
                      {f.unitLabel} · {fmt(f.kcal)} kcal
                    </span>
                  </span>
                </label>
                <button
                  type="button"
                  onClick={() => {
                    saveMenu(menu.filter((x) => x !== id));
                    setChecked((prev) => prev.filter((x) => x !== id));
                  }}
                  class="btn btn-ghost btn-sm px-2 text-[var(--text-muted)] shrink-0"
                >
                  Remove
                </button>
              </div>
            );
          })
        )}

        <button
          type="button"
          onClick={() => setEditing((v) => !v)}
          aria-expanded={editing}
          class="flex w-full items-center justify-between gap-2 pt-2 t-caption text-[var(--text-secondary)]"
        >
          <span>Edit weekday menu</span>
          <IconChevronDown
            size={15}
            class={`transition-transform duration-200 ${editing ? 'rotate-180' : ''}`}
          />
        </button>

        {editing && (
          <div class="space-y-2 pt-1">
            <input
              placeholder="Find a dish to add"
              aria-label="Find a menu dish"
              value={query}
              onInput={(e) => setQuery(e.currentTarget.value)}
              class="field field-sm"
            />
            {matches
              .filter((f) => !menu.includes(f.id))
              .slice(0, 20)
              .map((f) => (
                <button
                  key={f.id}
                  type="button"
                  onClick={() => saveMenu([...menu, f.id])}
                  class="flex w-full items-center justify-between gap-3 rounded-[12px] border border-[var(--border)] bg-[var(--surface)] px-3 py-2.5 text-left transition-colors duration-150 hover:border-[var(--border-strong)]"
                >
                  <span class="min-w-0">
                    <span class="t-body block truncate">{f.name}</span>
                    <span class="t-caption block tabular-nums">
                      {f.unitLabel} · {fmt(f.kcal)} kcal
                    </span>
                  </span>
                  <span class="t-caption font-semibold text-[var(--accent)] shrink-0">Add</span>
                </button>
              ))}
          </div>
        )}
      </div>

      <div class="shrink-0 border-t border-[var(--border)] bg-[var(--bg)]/95 px-5 py-3.5 space-y-2">
        {selectedFoods.length > 0 && (
          <p class="t-caption tabular-nums">
            {selectedFoods.length} {selectedFoods.length === 1 ? 'dish' : 'dishes'} ·{' '}
            {fmt(selectedKcal)} kcal
          </p>
        )}
        <button type="button" class="btn btn-primary btn-block" disabled={!checked.length} onClick={logSelected}>
          Log selected portions
        </button>
      </div>
    </div>
  );
}
