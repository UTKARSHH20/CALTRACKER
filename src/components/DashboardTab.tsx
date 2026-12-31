import { useEffect, useState } from 'preact/hooks';
import type { AppSettings, DayMeta, FoodItem, LogEntry, PlanConfig, WeightEntry } from '../types';
import {
  computeAdaptiveExpenditure,
  computeTrendWeights,
  getCycledDayTargets,
  getTrendDelta
} from '../engine/analytics';
import {
  addDays,
  formatShortDate,
  formatWeekdayShort,
  getWeekDates,
  toDateKey
} from '../engine/date';
import { GaugeDial, WeekStrip, WeightTrendChart } from './Charts';
import { IconArrowLeft, IconChevronRight, IconPlus } from './Icons';
import { Card, EmptyState, fmt } from './ui';
import { scaleMacros } from '../engine/search';
import { messDishesFor } from '../data/messWeek';

interface Props {
  logs: LogEntry[];
  dayMeta: DayMeta[];
  weights: WeightEntry[];
  plan: PlanConfig;
  settings: AppSettings;
  onSaveWeight: (entry: WeightEntry) => Promise<void> | void;
  onUpdateDayMeta: (date: string, patch: Partial<DayMeta>) => Promise<void> | void;
  onRunCheckIn: () => void;
  onNavigateTab: (tab: 'dashboard' | 'log' | 'plan' | 'more') => void;
  onOpenQuickLog: () => void;
  onOpenMess?: () => void;
  foods: FoodItem[];
  onLogItems: (entries: Omit<LogEntry, 'id' | 'createdAt'>[]) => Promise<void>;
  resetKey?: number;
}

const MACROS = [
  { key: 'protein', label: 'Protein', color: 'var(--dash-m-protein)' },
  { key: 'fat', label: 'Fat', color: 'var(--dash-m-fat)' },
  { key: 'carbs', label: 'Carbs', color: 'var(--dash-m-carbs)' }
] as const;

export function DashboardTab({
  logs,
  dayMeta,
  weights,
  plan,
  settings,
  onSaveWeight,
  onUpdateDayMeta,
  onRunCheckIn,
  onNavigateTab,
  onOpenQuickLog,
  onOpenMess,
  foods,
  onLogItems,
  resetKey
}: Props) {
  const [detailView, setDetailView] = useState<'none' | 'weight' | 'expenditure'>('none');

  useEffect(() => {
    if (resetKey) setDetailView('none');
  }, [resetKey]);
  const [showWeighIn, setShowWeighIn] = useState(false);
  const [weightInput, setWeightInput] = useState('');
  const [weightMsg, setWeightMsg] = useState<string | null>(null);
  const [showBurnForm, setShowBurnForm] = useState(false);
  const [burnInput, setBurnInput] = useState('');
  const [stepsInput, setStepsInput] = useState('');
  const [backupDismissed, setBackupDismissed] = useState(false);

  const today = toDateKey();
  const weekDates = getWeekDates(today);
  const todayMeta = dayMeta.find((m) => m.date === today);
  const todayDayType = todayMeta?.dayType ?? 'rest';
  const todayActiveBurn = todayMeta?.activeBurnedKcal ?? 0;
  const todaySteps = todayMeta?.steps ?? 0;
  const todayTargets = getCycledDayTargets(plan, todayDayType);

  const kcalByDate = new Map<string, number>();
  const proteinByDate = new Map<string, number>();
  let todayProtein = 0;
  let todayFat = 0;
  let todayCarbs = 0;
  let todayEntries = 0;
  for (const l of logs) {
    kcalByDate.set(l.date, (kcalByDate.get(l.date) ?? 0) + l.kcal);
    proteinByDate.set(l.date, (proteinByDate.get(l.date) ?? 0) + l.protein);
    if (l.date === today) {
      todayProtein += l.protein;
      todayFat += l.fat;
      todayCarbs += l.carbs;
      todayEntries += 1;
    }
  }

  const todayKcal = Math.round(kcalByDate.get(today) ?? 0);
  const remainingKcal = todayTargets.targetCalories - todayKcal;
  const weekBars = weekDates.map((d) => ({
    label: formatWeekdayShort(d),
    kcal: Math.round(kcalByDate.get(d) ?? 0),
    isToday: d === today
  }));

  const trendPoints = computeTrendWeights(weights);
  const latestTrend = trendPoints.length > 0 ? trendPoints[trendPoints.length - 1] : null;
  const latestScale =
    weights.length > 0 ? [...weights].sort((a, b) => b.date.localeCompare(a.date))[0] : null;
  const weekDelta = getTrendDelta(trendPoints, 7);

  const currentWeightRef = latestTrend?.trendKg ?? latestScale?.weightKg ?? null;
  const estWeeks =
    currentWeightRef !== null && plan.goalType !== 'maintain' && Math.abs(plan.rateKgPerWeek) >= 0.05
      ? Math.max(
          1,
          Math.ceil(Math.abs(plan.goalWeightKg - currentWeightRef) / Math.abs(plan.rateKgPerWeek))
        )
      : 0;

  const expenditure = computeAdaptiveExpenditure(logs, dayMeta, weights, plan, today);

  let last7Kcal = 0;
  let last7Protein = 0;
  let loggedDays7 = 0;
  for (let i = 6; i >= 0; i--) {
    const d = addDays(today, -i);
    const k = kcalByDate.get(d) ?? 0;
    if (k > 0) {
      last7Kcal += k;
      last7Protein += proteinByDate.get(d) ?? 0;
      loggedDays7++;
    }
  }
  const avgKcal7 = loggedDays7 > 0 ? Math.round(last7Kcal / loggedDays7) : 0;
  const avgProtein7 = loggedDays7 > 0 ? Math.round(last7Protein / loggedDays7) : 0;
  const energyBalance = loggedDays7 > 0 ? avgKcal7 - expenditure.kcal : 0;
  const targetPct = plan.targetCalories > 0 ? Math.round((avgKcal7 / plan.targetCalories) * 100) : 0;

  const daysSinceBackup = settings.lastBackupAt
    ? Math.floor((Date.now() - settings.lastBackupAt) / 86_400_000)
    : null;
  const backupWarning =
    logs.length >= 7 && daysSinceBackup === null
      ? { level: 'weekly' as const, text: 'No backup yet. Export once a week to protect your logs.' }
      : daysSinceBackup !== null && daysSinceBackup >= 30
        ? {
            level: 'monthly' as const,
            text: `Last backup was ${daysSinceBackup} days ago. Monthly export overdue.`
          }
        : daysSinceBackup !== null && daysSinceBackup >= 7
          ? {
              level: 'weekly' as const,
              text: `Last backup was ${daysSinceBackup} days ago. Weekly export due.`
            }
          : null;

  const handleQuickWeightSubmit = async (e: Event) => {
    e.preventDefault();
    const w = Math.round(Number(weightInput) * 100) / 100;
    if (!(w > 20 && w < 300)) {
      setWeightMsg('Enter a weight between 20 and 300 kg');
      return;
    }
    await onSaveWeight({ date: today, weightKg: w });
    setWeightInput('');
    setShowWeighIn(false);
    setWeightMsg(`Saved ${w.toFixed(1)} kg for today`);
    window.setTimeout(() => setWeightMsg(null), 2500);
  };

  const handleBurnSubmit = async (e: Event) => {
    e.preventDefault();
    const kcal = Math.max(0, Math.round(Number(burnInput) || 0));
    const steps = Math.max(0, Math.round(Number(stepsInput) || 0));
    await onUpdateDayMeta(today, { activeBurnedKcal: kcal, totalBurnedKcal: kcal, steps });
    setShowBurnForm(false);
  };

  const DetailHeader = ({ title }: { title: string }) => (
    <div class="flex items-center gap-1 -ml-2">
      <button onClick={() => setDetailView('none')} class="btn btn-ghost btn-sm px-2" aria-label="Back to Dashboard">
        <IconArrowLeft size={16} />
        <span>Back</span>
      </button>
      <h1 class="t-title ml-1">{title}</h1>
    </div>
  );

  if (detailView === 'weight') {
    const deltas = [3, 7, 14, 30, 90].map((d) => ({ days: d, res: getTrendDelta(trendPoints, d) }));
    return (
      <div class="space-y-4">
        <DetailHeader title="Weight trend" />

        <Card class="p-5">
          <WeightTrendChart points={trendPoints.slice(-30)} height={170} />
          <div class="flex items-center justify-between mt-4 gap-3 flex-wrap">
            <div class="flex items-center gap-4 t-caption">
              <span class="flex items-center gap-2">
                <span class="w-2.5 h-2.5 rounded-full bg-[var(--accent)] inline-block" /> Trend
              </span>
              <span class="flex items-center gap-2">
                <span class="w-2 h-2 rounded-full bg-[var(--text-secondary)] inline-block" /> Scale
              </span>
            </div>
            {estWeeks > 0 && (
              <span class="t-caption tabular-nums">~{estWeeks} wk to goal</span>
            )}
          </div>
        </Card>

        <Card class="p-5">
          <div class="grid grid-cols-3 gap-4">
            <div>
              <p class="eyebrow">Trend</p>
              <p class="t-headline mt-1.5 tabular-nums">
                {latestTrend ? `${latestTrend.trendKg.toFixed(1)} kg` : '—'}
              </p>
            </div>
            <div>
              <p class="eyebrow">Last weigh-in</p>
              <p class="t-headline mt-1.5 tabular-nums">
                {latestScale ? `${latestScale.weightKg.toFixed(1)} kg` : '—'}
              </p>
            </div>
            <div>
              <p class="eyebrow">7-day change</p>
              <p class="t-headline mt-1.5 tabular-nums">
                {weekDelta ? `${weekDelta.change > 0 ? '+' : ''}${weekDelta.change.toFixed(1)} kg` : '—'}
              </p>
            </div>
          </div>
        </Card>

        <form onSubmit={handleQuickWeightSubmit} class="flex items-center gap-2">
          <input
            type="number"
            step="0.1"
            inputMode="decimal"
            aria-label="Today's weight in kg"
            placeholder={latestScale ? `Today's weight (last ${latestScale.weightKg} kg)` : "Today's weight (kg)"}
            value={weightInput}
            onInput={(e) => setWeightInput((e.target as HTMLInputElement).value)}
            class="field flex-1"
          />
          <button type="submit" class="btn btn-primary shrink-0">
            Log weight
          </button>
        </form>

        {weightMsg && <p class="t-caption text-[var(--accent)]">{weightMsg}</p>}

        <Card class="p-5">
          <h3 class="t-headline mb-3">Change over time</h3>
          <div class="space-y-1">
            <div class="grid grid-cols-3 t-caption pb-2 border-b border-[var(--border)]">
              <span>Over</span>
              <span class="text-right">Change</span>
              <span class="text-right">Per week</span>
            </div>
            {deltas.map(({ days, res }) => (
              <div key={days} class="grid grid-cols-3 t-body tabular-nums py-1.5">
                <span class="text-[var(--text-secondary)]">{days} days</span>
                <span class="text-right">{res ? `${res.change.toFixed(2)} kg` : '—'}</span>
                <span class="text-right text-[var(--text-secondary)]">
                  {res ? `${res.perWeek.toFixed(2)} kg` : '—'}
                </span>
              </div>
            ))}
          </div>
        </Card>
      </div>
    );
  }

  if (detailView === 'expenditure') {
    const weighInWord = expenditure.weighIns === 1 ? 'weigh-in' : 'weigh-ins';
    const dayWord = expenditure.validLoggedDays === 1 ? 'day' : 'days';
    return (
      <div class="space-y-4">
        <DetailHeader title="Daily burn" />

        <Card class="p-5">
          <div class="grid grid-cols-3 gap-4">
            <div>
              <p class="eyebrow">Estimated burn</p>
              <p class="t-headline mt-1.5 tabular-nums">{fmt(expenditure.kcal)} kcal</p>
            </div>
            <div>
              <p class="eyebrow">Confidence</p>
              <p class="t-headline mt-1.5 tabular-nums">±{expenditure.confidenceRange}</p>
            </div>
            <div>
              <p class="eyebrow">Full log days</p>
              <p class="t-headline mt-1.5 tabular-nums">{expenditure.validLoggedDays}/21</p>
            </div>
          </div>
        </Card>

        <Card class="p-5 space-y-2.5">
          <h3 class="t-headline">How this is calculated</h3>
          <p class="t-sub">
            Your daily burn compares what you log with your smoothed weight trend. Partially logged
            days are left out so an incomplete day never skews the estimate.
          </p>
          <p class="t-caption text-[var(--accent)]">
            {expenditure.isCalibrated
              ? `Calibrated from ${expenditure.validLoggedDays} logged ${dayWord} and ${expenditure.weighIns} ${weighInWord}.`
              : `Needs 10 full log days and 3 weigh-ins over 3 weeks (you have ${expenditure.validLoggedDays} ${dayWord} and ${expenditure.weighIns} ${weighInWord}).`}
          </p>
        </Card>
      </div>
    );
  }

  const todayNetKcal = todayKcal - todayActiveBurn;
  const isFreshAccount = logs.length === 0;

  // The mess menu is stored Monday-first, the same as the Android app.
  const weekdayIndex = (new Date(`${today}T12:00:00`).getDay() + 6) % 7;
  const weekdayName = new Date(`${today}T12:00:00`).toLocaleDateString('en-GB', {
    weekday: 'long'
  });
  const messFoods = (settings.messMenu?.[String(weekdayIndex)] ?? [])
    .map((id) => foods.find((f) => f.id === id))
    .filter((f): f is FoodItem => Boolean(f));

  // A first-time visitor has no saved week, and the app's week is the one thing the site was
  // missing. When there is no menu of his own, the day comes from the shared week instead.
  const sharedDishes = messFoods.length === 0 ? messDishesFor(weekdayIndex) : [];
  const messRows: Array<{ key: string; name: string; unit: string; kcal: number; log: () => void }> =
    messFoods.length > 0
      ? messFoods.map((food) => ({
          key: food.id,
          name: food.name,
          unit: food.unitLabel,
          kcal: food.kcal,
          log: () => logMessFood(food)
        }))
      : sharedDishes.map((dish, idx) => ({
          key: `week-${idx}-${dish.name}`,
          name: dish.name,
          unit: dish.unit,
          kcal: dish.kcal,
          log: () => logMessDish(dish)
        }));

  const logMessDish = async (dish: { name: string; unit: string; kcal: number; protein: number; carbs: number; fat: number }) => {
    await onLogItems([
      {
        date: today,
        hour: new Date().getHours(),
        foodId: `mess:${dish.name.toLowerCase().replace(/[^a-z0-9]+/g, '-')}`,
        name: dish.name,
        unitLabel: dish.unit,
        quantity: 1,
        prepStyle: 'standard',
        kcal: dish.kcal,
        protein: dish.protein,
        carbs: dish.carbs,
        fat: dish.fat
      }
    ]);
  };

  const logMessFood = async (food: FoodItem) => {
    await onLogItems([
      {
        date: today,
        hour: new Date().getHours(),
        foodId: food.id,
        name: food.name,
        unitLabel: food.unitLabel,
        quantity: 1,
        prepStyle: 'standard',
        ...scaleMacros(food, 1, 'standard')
      }
    ]);
  };

  return (
    <div class="dash relative">
      <div class="dash-bg" aria-hidden="true" />

      <div class="relative z-10 mx-auto flex w-full max-w-[520px] flex-col gap-2">
        {/* Header */}
        <div class="flex h-[38px] items-center justify-between gap-3 px-0.5">
          <div class="flex flex-col gap-[3px]">
            <p class="dash-label">{weekdayName}</p>
            <h1 class="dash-date">{formatShortDate(today)}</h1>
          </div>
          <div class="flex items-center gap-2">
            <button type="button" class="dash-icon" aria-label="Log food" onClick={onOpenQuickLog}>
              <IconPlus size={15} />
            </button>
            <button type="button" class="dash-pill" onClick={() => setShowWeighIn((v) => !v)}>
              {showWeighIn ? 'Cancel' : 'Log weight'}
            </button>
          </div>
        </div>

        {showWeighIn && (
          <form onSubmit={handleQuickWeightSubmit} class="dash-glass flex items-center gap-2 px-3 py-2">
            <input
              type="number"
              step="0.1"
              inputMode="decimal"
              aria-label="Today's weight in kg"
              placeholder={latestScale ? `Today's weight (last ${latestScale.weightKg} kg)` : "Today's weight (kg)"}
              value={weightInput}
              onInput={(e) => setWeightInput((e.currentTarget as HTMLInputElement).value)}
              class="field field-sm flex-1"
              autofocus
            />
            <button type="submit" class="dash-chip">
              Save
            </button>
          </form>
        )}

        {weightMsg && <p class="dash-label px-1 text-[var(--accent)]">{weightMsg}</p>}

        {/* Hero: the one number that matters today */}
        <section class="dash-glass px-4 pb-2.5 pt-[13px]" data-key="intake">
          <div class="flex items-center justify-between gap-2">
            <p class="dash-label">Today&apos;s intake</p>
            <div class="flex items-center gap-2">
              {plan.carbCycling && (
                <span class="dash-tag">{todayDayType === 'workout' ? 'Workout day' : 'Rest day'}</span>
              )}
              <span class="font-mono text-[9.5px] tracking-[0.1em] text-[var(--text-muted)]">
                {todayEntries} {todayEntries === 1 ? 'entry' : 'entries'}
              </span>
            </div>
          </div>

          {isFreshAccount ? (
            <div class="py-6">
              <p class="dash-label">Day one</p>
              <h2 class="mt-2 text-[19px] font-semibold tracking-[-0.012em]">Your log starts empty</h2>
              <p class="t-sub mt-1.5 max-w-md">
                Log what you eat and this screen turns into your daily target, weekly trend and
                adaptive burn. Targets are already set to {fmt(todayTargets.targetCalories)} kcal and{' '}
                {todayTargets.targetProtein} g protein.
              </p>
              <button onClick={onOpenQuickLog} class="btn btn-primary mt-4">
                <IconPlus size={16} />
                <span>Log your first meal</span>
              </button>
            </div>
          ) : (
            <GaugeDial
              eaten={todayKcal}
              target={todayTargets.targetCalories}
              remaining={remainingKcal}
              protein={{ value: todayProtein, target: todayTargets.targetProtein }}
              fat={{ value: todayFat, target: todayTargets.targetFat }}
              carbs={{ value: todayCarbs, target: todayTargets.targetCarbs }}
              resetKey={resetKey}
            />
          )}

          <div class="mt-2 grid grid-cols-3 gap-2 border-t border-[var(--dash-edge-soft)] pt-3">
            {MACROS.map((m) => {
              const value = m.key === 'protein' ? todayProtein : m.key === 'fat' ? todayFat : todayCarbs;
              const target =
                m.key === 'protein'
                  ? todayTargets.targetProtein
                  : m.key === 'fat'
                    ? todayTargets.targetFat
                    : todayTargets.targetCarbs;
              return (
                <div key={m.key} class="min-w-0">
                  <div class="flex items-center gap-1.5 text-[10px] font-medium text-[var(--text-secondary)]">
                    <span class="h-1.5 w-1.5 shrink-0 rounded-full" style={{ background: m.color }} />
                    <span class="truncate">{m.label}</span>
                  </div>
                  <div class="mt-1 font-mono text-[11.5px] tabular-nums">
                    {fmt(value)}
                    <span class="text-[var(--text-muted)]">/{target} g</span>
                  </div>
                </div>
              );
            })}
          </div>

          <div class="mt-2.5 flex items-center justify-between gap-2 border-t border-[var(--dash-edge-soft)]">
            <span class="text-[10px] text-[var(--text-muted)]">
              {todayEntries === 0
                ? 'Nothing logged today yet'
                : `${todayEntries} ${todayEntries === 1 ? 'entry' : 'entries'} logged today`}
            </span>
            <button type="button" class="dash-link" onClick={() => onNavigateTab('log')}>
              Open today&apos;s log
              <IconChevronRight size={11} />
            </button>
          </div>
        </section>

        {/* This week */}
        <section class="dash-glass px-4 pb-3.5 pt-3.5" data-key="week">
          <div class="flex items-baseline justify-between gap-2">
            <h2 class="text-[13px] font-semibold tracking-[-0.005em]">This week</h2>
            <span class="font-mono text-[9.5px] tracking-[0.1em] text-[var(--text-muted)]">
              <span class="text-[var(--accent)]">{fmt(todayKcal)}</span> / {fmt(todayTargets.targetCalories)} kcal
            </span>
          </div>
          {weekBars.every((b) => b.kcal === 0) ? (
            <EmptyState
              title="No meals logged this week"
              body={`Bars appear here as you log. Your daily target is ${fmt(todayTargets.targetCalories)} kcal.`}
              action={
                <button onClick={onOpenQuickLog} class="btn btn-secondary btn-sm">
                  Log a meal
                </button>
              }
            />
          ) : (
            <WeekStrip days={weekBars} target={todayTargets.targetCalories} />
          )}
        </section>

        {/* The three numbers, then the activity line */}
        <section class="dash-glass overflow-hidden" data-key="numbers">
          <div class="grid grid-cols-3">
            <button
              type="button"
              onClick={() => setDetailView('expenditure')}
              class="min-w-0 px-3.5 pb-3 pt-3 text-left"
            >
              <span class="dash-label flex items-center gap-1">
                Daily burn
                <IconChevronRight size={9} />
              </span>
              <span class="dash-num mt-1.5 block text-[16px]">{fmt(expenditure.kcal)}</span>
              <span class="mt-0.5 block truncate text-[9.5px] text-[var(--text-muted)]">
                {expenditure.isCalibrated ? `±${expenditure.confidenceRange} kcal/day` : 'est. kcal/day'}
              </span>
            </button>

            <button
              type="button"
              onClick={() => setDetailView('weight')}
              class="min-w-0 border-l border-[var(--dash-edge-soft)] px-3.5 pb-3 pt-3 text-left"
            >
              <span class="dash-label flex items-center gap-1">
                Weight
                <IconChevronRight size={9} />
              </span>
              <span class="dash-num mt-1.5 block text-[16px]">
                {latestTrend ? `${latestTrend.trendKg.toFixed(1)} kg` : '—'}
              </span>
              <span class="mt-0.5 block truncate text-[9.5px] text-[var(--text-muted)]">
                {weekDelta
                  ? `${weekDelta.change > 0 ? '+' : ''}${weekDelta.change.toFixed(1)} kg / 7d`
                  : estWeeks > 0
                    ? `~${estWeeks} wk to goal`
                    : 'No weigh-ins yet'}
              </span>
            </button>

            <div class="min-w-0 border-l border-[var(--dash-edge-soft)] px-3.5 pb-3 pt-3">
              <span class="dash-label">Balance</span>
              <span class="dash-num mt-1.5 block text-[16px]">
                {loggedDays7 >= 3 ? `${energyBalance > 0 ? '+' : ''}${fmt(energyBalance)}` : '—'}
              </span>
              <span class="mt-0.5 block truncate text-[9.5px] text-[var(--text-muted)]">
                {loggedDays7 >= 3 ? 'kcal/day avg' : `${loggedDays7}/3 days logged`}
              </span>
            </div>
          </div>

          <div class="flex items-center justify-between gap-2 border-t border-[var(--dash-edge-soft)] px-4 py-2.5">
            <div class="min-w-0">
              <p class="text-[12px] font-semibold">Activity</p>
              <p class="mt-0.5 truncate text-[9.5px] text-[var(--text-muted)]">
                {todayActiveBurn > 0 || todaySteps > 0
                  ? `${fmt(todayActiveBurn)} kcal burned · ${todaySteps.toLocaleString('en-IN')} steps`
                  : 'Log active kcal and steps, or sync them from Health Connect in the Android app.'}
              </p>
            </div>
            <div class="flex shrink-0 items-center gap-2.5">
              <div class="text-right">
                <p class="dash-num text-[16px] text-[var(--accent)]">
                  {todayNetKcal >= 0 ? `+${fmt(todayNetKcal)}` : fmt(todayNetKcal)}
                </p>
                <p class="dash-label mt-0.5 text-[8px]">net kcal</p>
              </div>
              <button type="button" class="dash-ghost" onClick={() => {
                setBurnInput(todayActiveBurn > 0 ? String(todayActiveBurn) : '');
                setStepsInput(todaySteps > 0 ? String(todaySteps) : '');
                setShowBurnForm((v) => !v);
              }}>
                {showBurnForm ? 'Cancel' : todayActiveBurn > 0 ? 'Edit burn' : 'Log burn'}
              </button>
            </div>
          </div>

          {showBurnForm && (
            <form
              onSubmit={handleBurnSubmit}
              class="flex flex-wrap items-center gap-2 border-t border-[var(--dash-edge-soft)] px-4 py-2.5"
            >
              <input
                type="number"
                min="0"
                inputMode="numeric"
                aria-label="Burned kcal"
                placeholder="Burned kcal"
                value={burnInput}
                onInput={(e) => setBurnInput((e.currentTarget as HTMLInputElement).value)}
                class="field field-sm min-w-[110px] flex-1"
              />
              <input
                type="number"
                min="0"
                inputMode="numeric"
                aria-label="Steps"
                placeholder="Steps"
                value={stepsInput}
                onInput={(e) => setStepsInput((e.currentTarget as HTMLInputElement).value)}
                class="field field-sm min-w-[110px] flex-1"
              />
              <button type="submit" class="dash-chip">
                Save
              </button>
            </form>
          )}
        </section>

        {/* Today's mess */}
        <section class="dash-glass px-4 pb-1.5 pt-3.5" data-key="mess">
          <div class="flex items-end justify-between gap-2">
            <div>
              <p class="dash-label">Mess · {weekdayName}</p>
              <h2 class="mt-1 text-[13px] font-semibold tracking-[-0.005em]">Today&apos;s mess</h2>
            </div>
            <button type="button" class="dash-link" onClick={onOpenMess ?? onOpenQuickLog}>
              Edit menu
            </button>
          </div>

          {messRows.length === 0 ? (
            <div class="mt-2 border-t border-[var(--dash-edge-soft)] pt-3 pb-2">
              <p class="text-[12.5px] font-medium">No mess menu for today</p>
              <p class="mt-1 text-[10px] leading-relaxed text-[var(--text-muted)]">
                Set the week once in the mess menu and logging a meal here is one tap.
              </p>
              <button type="button" class="dash-ghost mt-2.5" onClick={onOpenQuickLog}>
                Fill the menu
              </button>
            </div>
          ) : (
            <div class="mt-2">
              {messRows.map((row, idx) => (
                <div
                  key={row.key}
                  class={`flex items-center gap-2 py-1.5 ${idx === 0 ? '' : 'border-t border-[var(--dash-edge-soft)]'}`}
                  style={{ minHeight: 40 }}
                >
                  <span class="min-w-0 flex-1">
                    <span class="block truncate text-[12px] font-medium">{row.name}</span>
                    <span class="mt-0.5 block truncate text-[9.5px] text-[var(--text-muted)]">
                      {row.unit}
                    </span>
                  </span>
                  <span class="shrink-0 font-mono text-[10.5px] tabular-nums text-[var(--text-secondary)]">
                    {fmt(row.kcal)}
                  </span>
                  <button type="button" class="dash-chip" onClick={() => row.log()}>
                    Log
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* Check-in */}
        <section class="dash-glass flex items-center justify-between gap-2 px-4 py-2.5" data-key="checkin">
          <div class="min-w-0">
            <p class="text-[11.5px] font-semibold">
              {expenditure.isCalibrated ? 'Weekly check-in ready' : 'Building your baseline'}
            </p>
            <p class="mt-0.5 font-mono text-[9px] tracking-[0.06em] text-[var(--text-muted)]">
              {expenditure.validLoggedDays}/10 logged days · {expenditure.weighIns}/3 weigh-ins
            </p>
          </div>
          <button
            type="button"
            class="dash-chip shrink-0"
            onClick={() => {
              onRunCheckIn();
              onNavigateTab('plan');
            }}
          >
            Review plan
          </button>
        </section>

        {/* Quiet footer */}
        <div class="flex items-center justify-between gap-2 px-1 pt-0.5">
          <span class="font-mono text-[8.5px] tracking-[0.02em] text-[var(--text-muted)]">
            7-day avg {loggedDays7 > 0 ? `${targetPct}%` : '—'} · protein {avgProtein7}/{plan.targetProtein} g
          </span>
          {backupWarning && !backupDismissed ? (
            <button
              type="button"
              class="font-mono text-[8.5px] tracking-[0.02em] text-[var(--text-muted)]"
              onClick={() => onNavigateTab('more')}
            >
              No backup · <span class="font-semibold text-[var(--accent)]">Export</span>
            </button>
          ) : null}
        </div>
      </div>
    </div>
  );
}
