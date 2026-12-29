import { useEffect, useState } from 'preact/hooks';
import type { AppSettings, DayMeta, LogEntry, PlanConfig, WeightEntry } from '../types';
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
import { CalorieRing, WeekBarChart, WeightTrendChart } from './Charts';
import { IconArrowLeft, IconChevronRight, IconPlus } from './Icons';
import { Card, EmptyState, Meter, fmt } from './ui';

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
  resetKey?: number;
}

const MACROS = [
  { key: 'protein', label: 'Protein', color: 'var(--macro-protein)' },
  { key: 'fat', label: 'Fat', color: 'var(--macro-fat)' },
  { key: 'carbs', label: 'Carbs', color: 'var(--macro-carbs)' }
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

  return (
    <div class="space-y-4 md:grid md:grid-cols-5 md:gap-x-5 md:gap-y-4 md:space-y-0 md:items-start">
      {/* Header */}
      <div class="flex items-end justify-between gap-3 md:col-span-5 md:row-start-1">
        <div>
          <p class="eyebrow">{formatWeekdayShort(today)}</p>
          <h1 class="t-title mt-1">{formatShortDate(today)}</h1>
        </div>
        <button
          onClick={() => setShowWeighIn((v) => !v)}
          class="btn btn-secondary btn-sm"
        >
          {showWeighIn ? 'Cancel' : 'Log weight'}
        </button>
      </div>

      {showWeighIn && (
        <form
          onSubmit={handleQuickWeightSubmit}
          class="flex items-center gap-2 md:col-span-5"
        >
          <input
            type="number"
            step="0.1"
            inputMode="decimal"
            aria-label="Today's weight in kg"
            placeholder={latestScale ? `Today's weight (last ${latestScale.weightKg} kg)` : "Today's weight (kg)"}
            value={weightInput}
            onInput={(e) => setWeightInput((e.target as HTMLInputElement).value)}
            autofocus
            class="field flex-1"
          />
          <button type="submit" class="btn btn-primary shrink-0">
            Save
          </button>
        </form>
      )}

      {weightMsg && <p class="t-caption text-[var(--accent)] md:col-span-5">{weightMsg}</p>}

      {/* Hero: the one number that matters today */}
      <Card hero class="p-5 md:col-span-5 md:row-start-2 md:p-6">
        {isFreshAccount ? (
          <div class="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
            <div class="min-w-0">
              <p class="eyebrow">Day one</p>
              <h2 class="t-title mt-1.5">Your log starts empty</h2>
              <p class="t-sub mt-1.5 max-w-md">
                Log what you eat and this screen turns into your daily target, weekly trend and
                adaptive burn. Targets are already set to {fmt(todayTargets.targetCalories)} kcal and{' '}
                {todayTargets.targetProtein} g protein.
              </p>
            </div>
            <button onClick={onOpenQuickLog} class="btn btn-primary shrink-0">
              <IconPlus size={16} />
              <span>Log your first meal</span>
            </button>
          </div>
        ) : (
          <>
            <div class="flex items-start justify-between gap-4">
              <div class="min-w-0">
                <div class="flex items-center gap-2 flex-wrap">
                  <p class="eyebrow">Today&apos;s intake</p>
                  {plan.carbCycling && (
                    <span class="text-[11px] font-medium px-2 py-0.5 rounded-full border border-[var(--border)] text-[var(--text-secondary)]">
                      {todayDayType === 'workout' ? 'Workout day' : 'Rest day'}
                    </span>
                  )}
                </div>
                <div class="flex items-baseline gap-2 mt-2">
                  <span class="t-display">
                    {fmt(remainingKcal >= 0 ? remainingKcal : Math.abs(remainingKcal))}
                  </span>
                  <span class="t-body text-[var(--text-secondary)]">
                    {remainingKcal >= 0 ? 'kcal left' : 'kcal over'}
                  </span>
                </div>
                <p class="t-sub mt-1">
                  {fmt(todayKcal)} / {fmt(todayTargets.targetCalories)} kcal eaten
                </p>
              </div>
              <CalorieRing eaten={todayKcal} target={todayTargets.targetCalories} size={92} />
            </div>

            <div class="grid grid-cols-3 gap-3 mt-5 max-w-xl">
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
                    <div class="flex items-baseline justify-between gap-1">
                      <span class="t-caption truncate">{m.label}</span>
                      <span class="t-caption text-[var(--text-primary)] tabular-nums">
                        {fmt(value)}
                        <span class="text-[var(--text-muted)]">/{target}g</span>
                      </span>
                    </div>
                    <Meter
                      value={value}
                      max={target}
                      color={m.color}
                      label={`${m.label} ${Math.round(value)} of ${target} grams`}
                      height={5}
                    />
                  </div>
                );
              })}
            </div>

            <button
              onClick={() => onNavigateTab('log')}
              class="mt-4 -mb-1 flex w-full items-center justify-between gap-2 pt-3 border-t border-[var(--border)] t-caption text-[var(--text-secondary)] hover:text-[var(--text-primary)] transition-colors"
            >
              <span>
                {todayEntries === 0
                  ? 'Nothing logged today yet'
                  : `${todayEntries} ${todayEntries === 1 ? 'entry' : 'entries'} logged today`}
              </span>
              <span class="flex items-center gap-1 text-[var(--accent)] font-medium">
                Open today&apos;s log <IconChevronRight size={14} />
              </span>
            </button>
          </>
        )}
      </Card>

      {/* Left column on desktop: the week */}
      <div class="space-y-4 md:col-span-3 md:row-start-3">
        {(settings.showWeeklyChart ?? true) && (
          <Card class="p-5">
            <div class="flex items-baseline justify-between gap-2 mb-1">
              <h2 class="t-headline">This week</h2>
              <span class="t-caption tabular-nums">Target {fmt(todayTargets.targetCalories)} kcal</span>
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
              <WeekBarChart days={weekBars} target={todayTargets.targetCalories} />
            )}
          </Card>
        )}

      </div>

      {/* Right column on desktop: the three numbers + activity */}
      <div class="space-y-4 md:col-span-2 md:row-start-3">
        <div class="grid grid-cols-3 gap-2.5 md:grid-cols-1 md:gap-2.5">
          <button
            onClick={() => setDetailView('expenditure')}
            class="card min-w-0 p-3.5 text-left transition-colors duration-150 hover:border-[var(--border-strong)] md:flex md:items-center md:justify-between md:gap-3"
          >
            <div class="min-w-0">
              <p class="eyebrow-sm md:eyebrow">Daily burn</p>
              <p class="t-headline mt-1 tabular-nums truncate">{fmt(expenditure.kcal)}</p>
              <p class="t-caption mt-0.5 text-[var(--text-muted)]">
                {expenditure.isCalibrated ? `±${expenditure.confidenceRange} kcal/day` : 'est. kcal/day'}
              </p>
            </div>
            <IconChevronRight size={14} class="hidden md:block text-[var(--text-muted)]" />
          </button>

          <button
            onClick={() => setDetailView('weight')}
            class="card min-w-0 p-3.5 text-left transition-colors duration-150 hover:border-[var(--border-strong)] md:flex md:items-center md:justify-between md:gap-3"
          >
            <div class="min-w-0">
              <p class="eyebrow-sm md:eyebrow">Weight</p>
              <p class="t-headline mt-1 tabular-nums truncate">
                {latestTrend ? `${latestTrend.trendKg.toFixed(1)} kg` : '—'}
              </p>
              <p class="t-caption mt-0.5 text-[var(--text-muted)] tabular-nums">
                {weekDelta
                  ? `${weekDelta.change > 0 ? '+' : ''}${weekDelta.change.toFixed(1)} kg / 7d`
                  : estWeeks > 0
                    ? `~${estWeeks} wk to goal`
                    : 'No weigh-ins yet'}
              </p>
            </div>
            <IconChevronRight size={14} class="hidden md:block text-[var(--text-muted)]" />
          </button>

          <div class="card min-w-0 p-3.5 md:flex md:items-center md:justify-between md:gap-3">
            <div class="min-w-0">
              <p class="eyebrow-sm md:eyebrow">Balance</p>
              <p class="t-headline mt-1 tabular-nums truncate">
                {loggedDays7 >= 3 ? `${energyBalance > 0 ? '+' : ''}${fmt(energyBalance)}` : '—'}
              </p>
              <p class="t-caption mt-0.5 text-[var(--text-muted)]">
                {loggedDays7 >= 3 ? 'kcal/day avg' : `${loggedDays7}/3 days logged`}
              </p>
            </div>
          </div>
        </div>

        {/* Check-in: quiet until there is enough data to act on */}
        <Card class="flex items-center justify-between gap-3 px-5 py-4">
          <div class="min-w-0">
            <p class="t-body font-medium">
              {expenditure.isCalibrated ? 'Weekly check-in ready' : 'Building your baseline'}
            </p>
            <p class="t-caption mt-0.5">
              {expenditure.isCalibrated
                ? 'Review the week and update your targets'
                : `${expenditure.validLoggedDays}/10 logged ${expenditure.validLoggedDays === 1 ? 'day' : 'days'} · ${expenditure.weighIns}/3 ${expenditure.weighIns === 1 ? 'weigh-in' : 'weigh-ins'}`}
            </p>
          </div>
          <button
            onClick={() => {
              onRunCheckIn();
              onNavigateTab('plan');
            }}
            class={`btn btn-sm shrink-0 ${expenditure.isCalibrated ? 'btn-primary' : 'btn-secondary'}`}
          >
            Review plan
          </button>
        </Card>

        <Card class="p-5">
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h2 class="t-headline">Activity</h2>
              <p class="t-caption mt-1">
                {todayActiveBurn > 0 || todaySteps > 0
                  ? `${fmt(todayActiveBurn)} kcal burned · ${todaySteps.toLocaleString('en-IN')} steps`
                  : 'Log active kcal and steps here, or sync them from Health Connect in the Android app.'}
              </p>
            </div>
            <div class="text-right shrink-0">
              <p class="t-headline tabular-nums text-[var(--accent)]">
                {todayNetKcal >= 0 ? `+${fmt(todayNetKcal)}` : fmt(todayNetKcal)}
              </p>
              <p class="eyebrow-sm">net</p>
            </div>
          </div>
          {showBurnForm ? (
            <form onSubmit={handleBurnSubmit} class="flex flex-wrap items-center gap-2 mt-3">
              <input
                type="number"
                min="0"
                inputMode="numeric"
                aria-label="Burned kcal"
                placeholder="Burned kcal"
                value={burnInput}
                onInput={(e) => setBurnInput((e.target as HTMLInputElement).value)}
                class="field field-sm flex-1 min-w-[110px]"
              />
              <input
                type="number"
                min="0"
                inputMode="numeric"
                aria-label="Steps"
                placeholder="Steps"
                value={stepsInput}
                onInput={(e) => setStepsInput((e.target as HTMLInputElement).value)}
                class="field field-sm flex-1 min-w-[110px]"
              />
              <button type="submit" class="btn btn-primary btn-sm shrink-0">
                Save
              </button>
            </form>
          ) : (
            <button
              type="button"
              onClick={() => {
                setBurnInput(todayActiveBurn > 0 ? String(todayActiveBurn) : '');
                setStepsInput(todaySteps > 0 ? String(todaySteps) : '');
                setShowBurnForm(true);
              }}
              class="btn btn-secondary btn-sm mt-3"
            >
              {todayActiveBurn > 0 ? 'Edit burn' : 'Log burn'}
            </button>
          )}
        </Card>
        {/* Week summary + backup nudge live together, quietly, below the fold of interest */}
        <Card class="divide-y divide-[var(--border)] md:col-span-5">
          <div class="flex items-center justify-between gap-3 px-5 py-3.5">
            <span class="t-caption">7-day average</span>
            <span class="t-caption text-[var(--text-primary)] tabular-nums text-right">
              {loggedDays7 > 0
                ? `${targetPct}% of target · ${avgProtein7} / ${plan.targetProtein} g protein`
                : 'No recent logs'}
            </span>
          </div>
          {backupWarning && !backupDismissed && (
            <div class="flex items-center justify-between gap-3 px-5 py-3">
              <span
                class={`t-caption ${backupWarning.level === 'monthly' ? 'text-[var(--warning)]' : ''}`}
              >
                {backupWarning.text}
              </span>
              <div class="flex items-center gap-1 shrink-0">
                <button onClick={() => onNavigateTab('more')} class="btn btn-ghost btn-sm text-[var(--accent)]">
                  Export
                </button>
                <button
                  type="button"
                  onClick={() => setBackupDismissed(true)}
                  aria-label="Dismiss backup reminder"
                  class="icon-btn w-9 h-9 text-[var(--text-muted)] text-lg leading-none"
                >
                  ×
                </button>
              </div>
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
