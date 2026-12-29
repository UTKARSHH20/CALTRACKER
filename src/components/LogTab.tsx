import { useEffect, useMemo, useState } from 'preact/hooks';
import type {
  AppSettings,
  DayMeta,
  DayStatus,
  DayType,
  FoodItem,
  LogEntry,
  PlanConfig
} from '../types';
import { computeFiberTarget, getCycledDayTargets } from '../engine/analytics';
import { suggestRemainingFoods } from '../engine/search';
import {
  addDays,
  formatHour,
  formatShortDate,
  formatWeekdayShort,
  getWeekDates,
  parseDateKey,
  toDateKey
} from '../engine/date';
import {
  IconChevronDown,
  IconChevronLeft,
  IconChevronRight,
  IconClose,
  IconCopy,
  IconDroplet,
  IconDumbbell,
  IconPlus,
  IconTimer
} from './Icons';
import { Card, EmptyState, Meter, fmt } from './ui';

interface Props {
  selectedDate: string;
  onSelectDate: (d: string) => void;
  logs: LogEntry[];
  dayMeta: DayMeta[];
  plan: PlanConfig;
  allFoods: FoodItem[];
  settings: AppSettings;
  onUpdateLog: (entry: LogEntry) => void;
  onDeleteLog: (id: string) => void;
  onRestoreLogs: (entries: LogEntry[]) => void;
  onSaveRecipe: (name: string, items: LogEntry[]) => void;
  onSetDayStatus: (date: string, status: DayStatus) => void;
  onUpdateDayMeta: (date: string, patch: Partial<DayMeta>) => void;
  onToggleFast: () => void;
  onSetFastingGoal: (hours: number) => void;
  onLogSuggestion: (food: FoodItem, grams: number, hour: number) => void;
  onCopyDay: (fromDate: string, toDate: string) => void;
  onCopyHourMeal: (fromDate: string, fromHour: number, toDate: string, toHour: number) => void;
  onOpenQuickLog: (hour: number) => void;
}

/**
 * The day is grouped into meals instead of eighteen equal hour rows. Each meal
 * owns one "add" affordance and its own subtotal, which is what makes the screen
 * scannable; the exact hour is still shown next to every entry and can be picked
 * in the log sheet. "Show all hours" brings back the full 24-hour grid.
 */
const MEALS: Array<{ id: string; label: string; hours: number[]; addHour: number }> = [
  { id: 'breakfast', label: 'Breakfast', hours: [5, 6, 7, 8, 9, 10], addHour: 8 },
  { id: 'lunch', label: 'Lunch', hours: [11, 12, 13, 14, 15], addHour: 13 },
  { id: 'snacks', label: 'Snacks', hours: [16, 17, 18], addHour: 17 },
  { id: 'dinner', label: 'Dinner', hours: [19, 20, 21, 22, 23], addHour: 20 },
  { id: 'late', label: 'Late night', hours: [0, 1, 2, 3, 4], addHour: 23 }
];

export function LogTab({
  selectedDate,
  onSelectDate,
  logs,
  dayMeta,
  plan,
  allFoods,
  settings,
  onUpdateLog,
  onDeleteLog,
  onRestoreLogs,
  onSaveRecipe,
  onSetDayStatus,
  onUpdateDayMeta,
  onToggleFast,
  onSetFastingGoal,
  onLogSuggestion,
  onCopyDay,
  onCopyHourMeal,
  onOpenQuickLog
}: Props) {
  const [expandedGroups, setExpandedGroups] = useState<Record<string, boolean>>({});
  const [editingId, setEditingId] = useState<string | null>(null);
  const [savedToast, setSavedToast] = useState<string | null>(null);
  const [undoDelete, setUndoDelete] = useState<{ label: string; items: LogEntry[] } | null>(null);
  const [nowMs, setNowMs] = useState(() => Date.now());
  const [showSuggestions, setShowSuggestions] = useState(false);
  const [showAllHours, setShowAllHours] = useState(false);
  const [confirmDeleteGroup, setConfirmDeleteGroup] = useState<string | null>(null);
  const today = toDateKey();
  const weekDates = getWeekDates(selectedDate);

  const dayLogs = logs.filter((l) => l.date === selectedDate);
  const loggedHours = new Set(dayLogs.map((l) => l.hour));
  const currentHour = new Date().getHours();
  const totals = dayLogs.reduce(
    (acc, l) => ({
      kcal: acc.kcal + l.kcal,
      protein: acc.protein + l.protein,
      fat: acc.fat + l.fat,
      carbs: acc.carbs + l.carbs,
      fiber: acc.fiber + (l.fiber ?? 0)
    }),
    { kcal: 0, protein: 0, fat: 0, carbs: 0, fiber: 0 }
  );

  const meta = dayMeta.find((m) => m.date === selectedDate);
  const currentStatus: DayStatus = meta?.status ?? 'normal';
  const dayType: DayType = meta?.dayType ?? 'rest';
  const waterMl = meta?.waterMl ?? 0;

  const dayTargets = getCycledDayTargets(plan, dayType);
  const fiberTarget = computeFiberTarget(dayTargets.targetCalories);
  const remaining = dayTargets.targetCalories - totals.kcal;

  const suggestions = useMemo(
    () =>
      suggestRemainingFoods(
        allFoods,
        {
          kcal: dayTargets.targetCalories - totals.kcal,
          protein: dayTargets.targetProtein - totals.protein,
          carbs: dayTargets.targetCarbs - totals.carbs,
          fat: dayTargets.targetFat - totals.fat
        },
        plan.profile?.dietaryPreference ?? 'non_veg',
        4
      ),
    [allFoods, dayTargets, totals, plan.profile?.dietaryPreference]
  );

  const fastingStart = settings.fastingStartAt ?? null;
  const fastingGoalHrs = settings.fastingGoalHours ?? 16;

  useEffect(() => {
    if (!fastingStart) return;
    setNowMs(Date.now());
    const id = window.setInterval(() => setNowMs(Date.now()), 60_000);
    return () => window.clearInterval(id);
  }, [fastingStart]);

  const elapsedHrs = fastingStart ? Math.max(0, (nowMs - fastingStart) / 3_600_000) : 0;

  const deleteWithUndo = (label: string, items: LogEntry[]) => {
    items.forEach((i) => onDeleteLog(i.id));
    setUndoDelete({ label, items });
    window.setTimeout(() => {
      setUndoDelete((curr) => (curr?.items === items ? null : curr));
    }, 5000);
  };

  const kcalByDate = new Map<string, number>();
  for (const l of logs) kcalByDate.set(l.date, (kcalByDate.get(l.date) ?? 0) + l.kcal);

  const toggleGroup = (gid: string) =>
    setExpandedGroups((prev) => ({ ...prev, [gid]: !prev[gid] }));

  const macroMeters = [
    { label: 'Protein', value: totals.protein, target: dayTargets.targetProtein, color: 'var(--macro-protein)' },
    { label: 'Fat', value: totals.fat, target: dayTargets.targetFat, color: 'var(--macro-fat)' },
    { label: 'Carbs', value: totals.carbs, target: dayTargets.targetCarbs, color: 'var(--macro-carbs)' },
    { label: 'Fiber', value: totals.fiber, target: fiberTarget, color: 'var(--macro-fiber)' }
  ];

  const renderHour = (hour: number) => {
    const hourLogs = dayLogs.filter((l) => l.hour === hour);
    const yesterdayDate = addDays(selectedDate, -1);
    const hasYesterdayHour = logs.some((l) => l.date === yesterdayDate && l.hour === hour);
    const grouped = new Map<string, LogEntry[]>();
    const singles: LogEntry[] = [];

    for (const item of hourLogs) {
      if (item.groupId) {
        const list = grouped.get(item.groupId) ?? [];
        list.push(item);
        grouped.set(item.groupId, list);
      } else {
        singles.push(item);
      }
    }

    return (
      <div key={hour} class="flex items-start gap-3">
        <div class="w-11 pt-2.5 t-caption text-[var(--text-muted)] tabular-nums shrink-0">
          {formatHour(hour)}
        </div>

        <div class="flex-1 min-w-0 space-y-2">
          <div class="flex items-center justify-between gap-2">
            <div class="flex items-center gap-2">
              <button
                onClick={() => onOpenQuickLog(hour)}
                class="w-9 h-9 rounded-[10px] border border-[var(--border)] bg-[var(--surface)] text-[var(--text-secondary)] hover:text-[var(--accent)] hover:border-[var(--accent-line)] flex items-center justify-center transition-colors duration-150"
                aria-label={`Add food at ${formatHour(hour)}`}
              >
                <IconPlus size={15} />
              </button>
              {singles.length >= 2 && (
                <button
                  onClick={() => {
                    const name = `${formatHour(hour)} Meal`;
                    onSaveRecipe(name, singles);
                    setSavedToast(`Saved "${name}" to Combos & Library`);
                    setTimeout(() => setSavedToast(null), 2500);
                  }}
                  class="btn btn-ghost btn-sm px-2 text-[var(--accent)]"
                >
                  Save combo
                </button>
              )}
            </div>
            {hourLogs.length > 0 ? (
              <span class="t-caption text-[var(--text-muted)] tabular-nums">
                {fmt(hourLogs.reduce((s, x) => s + x.kcal, 0))} kcal ·{' '}
                {Math.round(hourLogs.reduce((s, x) => s + x.protein, 0))}P{' '}
                {Math.round(hourLogs.reduce((s, x) => s + x.fat, 0))}F{' '}
                {Math.round(hourLogs.reduce((s, x) => s + x.carbs, 0))}C
              </span>
            ) : hasYesterdayHour ? (
              <button
                onClick={() => onCopyHourMeal(yesterdayDate, hour, selectedDate, hour)}
                class="btn btn-ghost btn-sm px-2 text-[var(--text-muted)]"
                title="Copy yesterday's meal from this hour"
              >
                <IconCopy size={12} />
                <span>Copy</span>
              </button>
            ) : null}
          </div>

          {/* Grouped combo meals */}
          {Array.from(grouped.entries()).map(([gid, items]) => {
            const sumKcal = Math.round(items.reduce((s, x) => s + x.kcal, 0));
            const sumP = Math.round(items.reduce((s, x) => s + x.protein, 0));
            const sumF = Math.round(items.reduce((s, x) => s + x.fat, 0));
            const sumC = Math.round(items.reduce((s, x) => s + x.carbs, 0));
            const isOpen = !!expandedGroups[gid];
            return (
              <div key={gid} class="rounded-[14px] border border-[var(--border)] bg-[var(--surface)] p-3">
                <div class="flex items-center justify-between gap-2">
                  <button
                    onClick={() => toggleGroup(gid)}
                    class="text-left flex-1 min-w-0 flex items-center gap-2"
                    aria-expanded={isOpen}
                  >
                    <span class="min-w-0">
                      <span class="t-body font-medium block truncate">
                        {items[0].groupName ?? 'Meal'}
                      </span>
                      <span class="t-caption block tabular-nums">
                        {items.length} items · {sumP}P {sumF}F {sumC}C
                      </span>
                    </span>
                  </button>
                  <span class="t-body font-semibold tabular-nums shrink-0">{fmt(sumKcal)}</span>
                  <button
                    onClick={() => toggleGroup(gid)}
                    class="icon-btn w-9 h-9 shrink-0"
                    aria-label={isOpen ? 'Collapse meal' : 'Expand meal'}
                  >
                    {isOpen ? <IconChevronDown size={15} /> : <IconChevronRight size={15} />}
                  </button>
                  {confirmDeleteGroup === gid ? (
                    <button
                      onClick={() => {
                        deleteWithUndo(items[0].groupName ?? 'Meal', items);
                        setConfirmDeleteGroup(null);
                      }}
                      class="btn btn-sm shrink-0 bg-[var(--danger)] text-white border-transparent"
                    >
                      Remove
                    </button>
                  ) : (
                    <button
                      onClick={() => {
                        setConfirmDeleteGroup(gid);
                        window.setTimeout(() => {
                          setConfirmDeleteGroup((curr) => (curr === gid ? null : curr));
                        }, 3000);
                      }}
                      class="icon-btn w-9 h-9 shrink-0 hover:text-[var(--danger)]"
                      aria-label="Delete meal"
                    >
                      <IconClose size={14} />
                    </button>
                  )}
                </div>

                {isOpen && (
                  <div class="mt-2 pt-2 border-t border-[var(--border)] space-y-1">
                    {items.map((item) => (
                      <div key={item.id} class="flex items-center justify-between gap-2 t-sub">
                        <span class="truncate">
                          {item.name} ({item.quantity} × {item.unitLabel})
                        </span>
                        <div class="flex items-center gap-1 shrink-0">
                          <span class="tabular-nums text-[var(--text-primary)]">{fmt(item.kcal)}</span>
                          <button
                            onClick={() => deleteWithUndo(item.name, [item])}
                            class="icon-btn w-8 h-8 hover:text-[var(--danger)]"
                            aria-label="Delete item"
                          >
                            <IconClose size={13} />
                          </button>
                        </div>
                      </div>
                    ))}
                    <button
                      onClick={() => {
                        const name = items[0].groupName ?? 'Saved Meal';
                        onSaveRecipe(name, items);
                        setSavedToast(`Saved "${name}" to Combos & Library`);
                        setTimeout(() => setSavedToast(null), 2500);
                      }}
                      class="btn btn-ghost btn-sm px-0 text-[var(--accent)]"
                    >
                      Save as recipe
                    </button>
                  </div>
                )}
              </div>
            );
          })}

          {/* Single items */}
          {singles.map((item) => {
            const isEditing = editingId === item.id;
            const scaleQty = (nextQty: number) => {
              if (nextQty <= 0 || item.quantity <= 0) return;
              const ratio = nextQty / item.quantity;
              onUpdateLog({
                ...item,
                quantity: nextQty,
                kcal: Math.round(item.kcal * ratio),
                protein: Math.round(item.protein * ratio * 10) / 10,
                fat: Math.round(item.fat * ratio * 10) / 10,
                carbs: Math.round(item.carbs * ratio * 10) / 10
              });
            };
            return (
              <div
                key={item.id}
                class="rounded-[14px] border border-[var(--border)] bg-[var(--surface)] px-3 py-2.5"
              >
                <div class="flex items-center justify-between gap-2">
                  <button
                    onClick={() => setEditingId(isEditing ? null : item.id)}
                    class="min-w-0 text-left flex-1"
                    aria-expanded={isEditing}
                  >
                    <span class="t-body font-medium block leading-snug line-clamp-2">
                      {item.name}
                      {item.prepStyle !== 'standard' && (
                        <span class="ml-2 text-[11px] px-1.5 py-0.5 rounded-md bg-[var(--surface-raised)] text-[var(--text-secondary)] align-middle">
                          {item.prepStyle === 'home' ? 'Light oil' : 'Hotel/Ghee'}
                        </span>
                      )}
                    </span>
                    <span class="t-caption block tabular-nums">
                      {item.quantity} × {item.unitLabel} · {Math.round(item.protein)}P{' '}
                      {Math.round(item.fat)}F {Math.round(item.carbs)}C
                    </span>
                  </button>
                  <div class="flex items-center gap-0.5 shrink-0">
                    <span class="t-body font-semibold tabular-nums">{fmt(item.kcal)}</span>
                    <button
                      onClick={() => deleteWithUndo(item.name, [item])}
                      class="icon-btn w-9 h-9 hover:text-[var(--danger)]"
                      aria-label="Delete item"
                    >
                      <IconClose size={14} />
                    </button>
                  </div>
                </div>
                {isEditing && (
                  <div class="flex items-center justify-between pt-2 mt-2 border-t border-[var(--border)] gap-2">
                    <span class="t-caption">Portion</span>
                    <div class="flex items-center gap-1.5">
                      {[0.5, 1, 1.5, 2, 3].map((q) => (
                        <button
                          key={q}
                          onClick={() => scaleQty(q)}
                          aria-pressed={item.quantity === q}
                          class="chip h-8 min-h-0 px-2.5 tabular-nums"
                        >
                          {q}×
                        </button>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </div>
    );
  };

  return (
    <div class="space-y-4">
      {/* Header */}
      <div class="flex items-end justify-between gap-3">
        <div class="min-w-0">
          <p class="eyebrow">{selectedDate === today ? 'Today' : formatWeekdayShort(selectedDate)}</p>
          <h1 class="t-title mt-1 truncate">{formatShortDate(selectedDate)}</h1>
        </div>
        <div class="flex items-center gap-1.5 shrink-0">
          {selectedDate !== today && (
            <button onClick={() => onSelectDate(today)} class="btn btn-secondary btn-sm">
              Today
            </button>
          )}
          <button
            onClick={() => onSelectDate(addDays(selectedDate, -1))}
            class="icon-btn border border-[var(--border)] bg-[var(--surface)]"
            aria-label="Previous day"
          >
            <IconChevronLeft size={16} />
          </button>
          <button
            onClick={() => onSelectDate(addDays(selectedDate, 1))}
            class="icon-btn border border-[var(--border)] bg-[var(--surface)]"
            aria-label="Next day"
          >
            <IconChevronRight size={16} />
          </button>
        </div>
      </div>

      {/* Week strip */}
      <div class="grid grid-cols-7 gap-1">
        {weekDates.map((d) => {
          const dayNum = parseDateKey(d).getDate();
          const active = d === selectedDate;
          const kcal = kcalByDate.get(d) ?? 0;
          const logged = kcal > 0;
          return (
            <button
              key={d}
              onClick={() => onSelectDate(d)}
              aria-current={active ? 'date' : undefined}
              class={`py-2 rounded-[14px] flex flex-col items-center gap-1 transition-colors duration-150 ${
                active ? 'bg-[var(--surface-raised)]' : 'hover:bg-[var(--surface)]'
              }`}
            >
              <span class="text-[11px] font-medium text-[var(--text-muted)]">
                {formatWeekdayShort(d)}
              </span>
              <span
                class={`w-8 h-8 rounded-full flex items-center justify-center text-[13px] tabular-nums transition-colors duration-150 ${
                  active
                    ? 'bg-[var(--accent)] text-[var(--accent-ink)] font-semibold'
                    : logged
                      ? 'text-[var(--text-primary)] font-medium ring-1 ring-[var(--border-strong)]'
                      : 'text-[var(--text-muted)]'
                }`}
              >
                {dayNum}
              </span>
              <span
                class={`w-1 h-1 rounded-full ${logged && !active ? 'bg-[var(--accent)]' : 'bg-transparent'}`}
              />
            </button>
          );
        })}
      </div>

      {/* Day summary */}
      <Card class="p-5">
        <div class="flex items-end justify-between gap-3">
          <div class="min-w-0">
            <p class="eyebrow">Eaten</p>
            <div class="flex items-baseline gap-2 mt-1.5">
              <span class="t-display">{fmt(totals.kcal)}</span>
              <span class="t-sub">/ {fmt(dayTargets.targetCalories)} kcal</span>
            </div>
          </div>
          <span
            class={`chip shrink-0 ${remaining >= 0 ? '' : 'text-[var(--warning)] border-[var(--warning)]/50'}`}
          >
            {remaining >= 0 ? `${fmt(remaining)} left` : `${fmt(Math.abs(remaining))} over`}
          </span>
        </div>

        <div class="grid grid-cols-2 sm:grid-cols-4 gap-x-4 gap-y-3 mt-4">
          {macroMeters.map((m) => (
            <div key={m.label} class="min-w-0">
              <div class="flex items-baseline justify-between gap-1">
                <span class="t-caption truncate">{m.label}</span>
                <span class="t-caption text-[var(--text-primary)] tabular-nums">
                  {Math.round(m.value)}
                  <span class="text-[var(--text-muted)]">/{m.target}</span>
                </span>
              </div>
              <Meter
                value={m.value}
                max={m.target}
                color={m.color}
                height={5}
                label={`${m.label} ${Math.round(m.value)} of ${m.target} grams`}
              />
            </div>
          ))}
        </div>

        {/* Day tools */}
        <div class="flex flex-wrap items-center gap-2 pt-4 mt-4 border-t border-[var(--border)]">
          <span class="chip cursor-default tabular-nums">
            <IconDroplet size={13} class="text-[var(--accent)]" />
            {(waterMl / 1000).toFixed(2)} L
          </span>
          <button
            onClick={() => onUpdateDayMeta(selectedDate, { waterMl: waterMl + 250 })}
            class="chip hover:text-[var(--text-primary)]"
          >
            +250 ml
          </button>
          <button
            onClick={() => onUpdateDayMeta(selectedDate, { waterMl: waterMl + 500 })}
            class="chip hover:text-[var(--text-primary)]"
          >
            +500 ml
          </button>

          {plan.carbCycling && (
            <button
              onClick={() =>
                onUpdateDayMeta(selectedDate, { dayType: dayType === 'workout' ? 'rest' : 'workout' })
              }
              aria-pressed={dayType === 'workout'}
              class="chip"
            >
              <IconDumbbell size={13} />
              <span>{dayType === 'workout' ? 'Workout day' : 'Rest day'}</span>
            </button>
          )}

          {(settings.showFastingTimer ?? true) && (
            <span class="flex items-center gap-1">
              <button onClick={onToggleFast} aria-pressed={!!fastingStart} class="chip tabular-nums">
                <IconTimer size={13} />
                <span>{fastingStart ? `${elapsedHrs.toFixed(1)}/${fastingGoalHrs}h` : 'Start fast'}</span>
              </button>
              <select
                aria-label="Fasting goal hours"
                value={fastingGoalHrs}
                onChange={(e) => onSetFastingGoal(Number((e.target as HTMLSelectElement).value))}
                class="h-[34px] px-2 rounded-full bg-[var(--surface)] border border-[var(--border)] text-[13px] text-[var(--text-secondary)] tabular-nums"
              >
                {[14, 16, 18, 20].map((h) => (
                  <option key={h} value={h}>
                    {h}h
                  </option>
                ))}
              </select>
            </span>
          )}
        </div>
      </Card>

      {/* Suggestions */}
      {suggestions.length > 0 && remaining > 0 && (
        <Card class="overflow-hidden">
          <button
            onClick={() => setShowSuggestions(!showSuggestions)}
            aria-expanded={showSuggestions}
            class="w-full flex items-center justify-between gap-3 px-5 py-3.5 text-left"
          >
            <span class="min-w-0">
              <span class="t-body font-medium block">What fits your remaining macros</span>
              <span class="t-caption block tabular-nums">
                {fmt(Math.max(0, remaining))} kcal and{' '}
                {Math.max(0, Math.round(dayTargets.targetProtein - totals.protein))} g protein left
              </span>
            </span>
            <IconChevronDown
              size={16}
              class={`shrink-0 text-[var(--text-muted)] transition-transform duration-200 ${
                showSuggestions ? 'rotate-180' : ''
              }`}
            />
          </button>
          {showSuggestions && (
            <div class="px-5 pb-4 pt-1 space-y-1 border-t border-[var(--border)]">
              {suggestions.map((s) => (
                <div key={s.food.id} class="flex items-center justify-between gap-3 py-2">
                  <div class="min-w-0">
                    <p class="t-body truncate">
                      {s.grams}g {s.food.name}
                    </p>
                    <p class="t-caption tabular-nums">
                      {s.macros.kcal} kcal · {s.macros.protein}P {s.macros.fat}F {s.macros.carbs}C
                    </p>
                  </div>
                  <button
                    onClick={() => onLogSuggestion(s.food, s.grams, new Date().getHours())}
                    class="btn btn-secondary btn-sm shrink-0"
                  >
                    Log
                  </button>
                </div>
              ))}
            </div>
          )}
        </Card>
      )}

      {/* Day status + copy */}
      <div class="flex items-center justify-between gap-2 flex-wrap">
        <div class="seg w-full sm:w-auto" role="group" aria-label="How this day was logged">
          {(
            [
              ['normal', 'Logged'],
              ['partial', 'Partial'],
              ['fasted', 'Fasted']
            ] as const
          ).map(([val, label]) => (
            <button
              key={val}
              type="button"
              aria-pressed={currentStatus === val}
              onClick={() => onSetDayStatus(selectedDate, val)}
            >
              {label}
            </button>
          ))}
        </div>
        <button onClick={() => onCopyDay(addDays(selectedDate, -1), selectedDate)} class="btn btn-secondary btn-sm">
          <IconCopy size={13} />
          <span>Copy yesterday</span>
        </button>
      </div>

      {savedToast && (
        <div class="rounded-[14px] border border-[var(--border-strong)] bg-[var(--surface-raised)] px-4 py-2.5 t-caption text-[var(--accent)]">
          {savedToast}
        </div>
      )}

      {/* Timeline */}
      {dayLogs.length === 0 ? (
        <EmptyState
          title="Nothing logged for this day"
          body="Add what you ate and the targets above fill in. Copying yesterday is the fastest way to start a repeat day."
          action={
            <div class="flex flex-wrap gap-2">
              <button onClick={() => onOpenQuickLog(currentHour)} class="btn btn-primary btn-sm">
                Log food
              </button>
              <button
                onClick={() => onCopyDay(addDays(selectedDate, -1), selectedDate)}
                class="btn btn-secondary btn-sm"
              >
                Copy yesterday
              </button>
            </div>
          }
        />
      ) : null}

      {showAllHours ? (
        <div class="space-y-3">
          {Array.from({ length: 24 }, (_, i) => i).map((hour) => renderHour(hour))}
        </div>
      ) : (
        <div class="space-y-4">
          {MEALS.map((meal) => {
            const mealLogs = dayLogs.filter((l) => meal.hours.includes(l.hour));
            const mealKcal = Math.round(mealLogs.reduce((s, x) => s + x.kcal, 0));
            const mealHours = Array.from(new Set(mealLogs.map((l) => l.hour))).sort((a, b) => a - b);
            const yesterdayDate = addDays(selectedDate, -1);
            const yesterdayMeal = logs.filter(
              (l) => l.date === yesterdayDate && meal.hours.includes(l.hour)
            );
            return (
              <section key={meal.id} class="space-y-2.5">
                <div class="flex items-center justify-between gap-2 pt-1">
                  <div class="flex items-baseline gap-2 min-w-0">
                    <h2 class="t-headline">{meal.label}</h2>
                    {mealLogs.length > 0 && (
                      <span class="t-caption tabular-nums">{fmt(mealKcal)} kcal</span>
                    )}
                  </div>
                  <div class="flex items-center gap-1 shrink-0">
                    {mealLogs.length === 0 && yesterdayMeal.length > 0 && (
                      <button
                        onClick={() =>
                          yesterdayMeal.forEach((l) =>
                            onCopyHourMeal(yesterdayDate, l.hour, selectedDate, l.hour)
                          )
                        }
                        class="btn btn-ghost btn-sm px-2 text-[var(--text-muted)]"
                      >
                        <IconCopy size={12} />
                        <span>Yesterday</span>
                      </button>
                    )}
                    <button
                      onClick={() => onOpenQuickLog(meal.addHour)}
                      class="btn btn-ghost btn-sm px-2 text-[var(--accent)]"
                      aria-label={`Add food to ${meal.label}`}
                    >
                      <IconPlus size={14} />
                      <span>Add</span>
                    </button>
                  </div>
                </div>
                {mealHours.length === 0 ? (
                  <button
                    onClick={() => onOpenQuickLog(meal.addHour)}
                    class="w-full text-left rounded-[14px] border border-dashed border-[var(--border-strong)] px-4 py-3 t-caption text-[var(--text-muted)] hover:border-[var(--accent-line)] hover:text-[var(--text-secondary)] transition-colors"
                  >
                    Nothing logged for {meal.label.toLowerCase()}
                  </button>
                ) : (
                  <div class="space-y-2.5">{mealHours.map((hour) => renderHour(hour))}</div>
                )}
              </section>
            );
          })}
        </div>
      )}

      <div class="flex justify-center pt-1">
        <button onClick={() => setShowAllHours((v) => !v)} class="btn btn-ghost btn-sm">
          {showAllHours ? 'Group into meals' : 'Show all 24 hours'}
        </button>
      </div>

      {/* Undo */}
      {undoDelete && (
        <div
          role="status"
          class="fixed bottom-24 md:bottom-6 left-1/2 -translate-x-1/2 z-40 flex items-center gap-3 rounded-full border border-[var(--border-strong)] bg-[var(--surface-raised)] px-4 py-2.5 shadow-[var(--shadow-2)] animate-[toastIn_var(--dur-2)_var(--ease-out)]"
        >
          <span class="t-caption text-[var(--text-primary)] truncate max-w-[60vw]">
            Removed {undoDelete.label}
          </span>
          <button
            onClick={() => {
              onRestoreLogs(undoDelete.items);
              setUndoDelete(null);
            }}
            class="t-caption font-semibold text-[var(--accent)] shrink-0"
          >
            Undo
          </button>
        </div>
      )}
    </div>
  );
}
