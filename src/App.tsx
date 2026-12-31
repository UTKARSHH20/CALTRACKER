import { useCallback, useEffect, useMemo, useState } from 'preact/hooks';
import type {
  AppSettings,
  DayMeta,
  DayStatus,
  FoodItem,
  LogEntry,
  PlanConfig,
  SavedRecipe,
  WeightEntry
} from './types';
import indianFoodsJson from './data/indianFoods.json';
import { db, DEFAULT_PLAN, requestPersistentStorage } from './db/storage';
import {
  computeAdaptiveExpenditure,
  computeMacroTargets,
  computeTrendWeights
} from './engine/analytics';
import { scaleMacrosByGrams } from './engine/search';
import { toDateKey } from './engine/date';
import { DashboardTab } from './components/DashboardTab';
import { LogTab } from './components/LogTab';
import { QuickLogModal } from './components/QuickLogModal';
import { PlanTab } from './components/PlanTab';
import { MoreTab } from './components/MoreTab';
import { ProfileSetup } from './components/ProfileSetup';
import { IconDashboard, IconDownload, IconLog, IconMore, IconPlan, IconPlus } from './components/Icons';
import { LoadingScreen } from './components/ui';
import { ToastHost } from './components/Toast';

type Tab = 'dashboard' | 'log' | 'plan' | 'more';

const BUILTIN_FOODS = indianFoodsJson as FoodItem[];

export function App() {
  const [tab, setTab] = useState<Tab>('dashboard');
  const [dashboardResetKey, setDashboardResetKey] = useState(0);
  const [selectedDate, setSelectedDate] = useState(toDateKey());
  const [quickLogHour, setQuickLogHour] = useState<number | null>(null);
  // The dashboard's "Edit menu" opens the sheet on the mess week; every other entry point opens on
  // the food search.
  const [quickLogTab, setQuickLogTab] = useState<'search' | 'mess'>('search');

  const [logs, setLogs] = useState<LogEntry[]>([]);
  const [dayMeta, setDayMeta] = useState<DayMeta[]>([]);
  const [weights, setWeights] = useState<WeightEntry[]>([]);
  const [plan, setPlan] = useState<PlanConfig>(DEFAULT_PLAN);
  const [customFoods, setCustomFoods] = useState<FoodItem[]>([]);
  const [recipes, setRecipes] = useState<SavedRecipe[]>([]);
  const [settings, setSettings] = useState<AppSettings>({});
  /** Kept out of `settings` on purpose: it is never written into a backup. */
  const [photoScanKey, setPhotoScanKey] = useState('');
  const [loaded, setLoaded] = useState(false);

  const loadAll = useCallback(async () => {
    const [l, dm, w, p, cf, r, s, scanKey] = await Promise.all([
      db.getAllLogs(),
      db.getAllDayMeta(),
      db.getAllWeights(),
      db.getPlan(),
      db.getAllCustomFoods(),
      db.getAllRecipes(),
      db.getSettings(),
      db.getPhotoScanKey()
    ]);
    setLogs(l);
    setDayMeta(dm);
    setWeights(w);
    setPlan(p);
    setCustomFoods(cf);
    setRecipes(r);
    setSettings(s);
    setPhotoScanKey(scanKey);
    setLoaded(true);
  }, []);

  useEffect(() => {
    loadAll();
    requestPersistentStorage().then((persisted) => {
      if (persisted) {
        db.getSettings().then((s) => {
          if (!s.storagePersisted) {
            const next = { ...s, storagePersisted: true };
            db.putSettings(next);
            setSettings(next);
          }
        });
      }
    });
  }, [loadAll]);

  const allFoods = useMemo(() => [...customFoods, ...BUILTIN_FOODS], [customFoods]);

  useEffect(() => {
    const theme = settings.themeMode ?? 'dark';
    const accent = settings.accentColor ?? 'amber';
    document.documentElement.dataset.theme = theme;
    document.documentElement.dataset.accent = accent;
    document.documentElement.classList.toggle('dark', theme === 'dark');
    const metaTheme = document.querySelector('meta[name="theme-color"]');
    if (metaTheme) {
      metaTheme.setAttribute('content', theme === 'light' ? '#F6F5F1' : '#121210');
    }
  }, [settings.themeMode, settings.accentColor]);

  useEffect(() => {
    window.scrollTo(0, 0);
  }, [tab]);

  useEffect(() => {
    let lastTouchEnd = 0;
    const onGesture = (e: Event) => e.preventDefault();
    const onMultiTouch = (e: TouchEvent) => {
      if (e.touches.length > 1) e.preventDefault();
    };
    const onTouchEnd = (e: TouchEvent) => {
      const now = Date.now();
      const target = e.target as HTMLElement | null;
      if (
        now - lastTouchEnd <= 350 &&
        target &&
        !target.closest('button, a, input, select, textarea, label, [role="switch"]')
      ) {
        e.preventDefault();
      }
      lastTouchEnd = now;
    };
    const onWheel = (e: WheelEvent) => {
      if (e.ctrlKey || e.metaKey) e.preventDefault();
    };
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && ['+', '-', '=', '_', '0'].includes(e.key)) {
        e.preventDefault();
      }
    };
    document.addEventListener('gesturestart', onGesture, { passive: false });
    document.addEventListener('gesturechange', onGesture, { passive: false });
    document.addEventListener('gestureend', onGesture, { passive: false });
    document.addEventListener('touchstart', onMultiTouch, { passive: false });
    document.addEventListener('touchmove', onMultiTouch, { passive: false });
    document.addEventListener('touchend', onTouchEnd, { passive: false });
    document.addEventListener('dblclick', onGesture, { passive: false });
    window.addEventListener('wheel', onWheel, { passive: false });
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('gesturestart', onGesture);
      document.removeEventListener('gesturechange', onGesture);
      document.removeEventListener('gestureend', onGesture);
      document.removeEventListener('touchstart', onMultiTouch);
      document.removeEventListener('touchmove', onMultiTouch);
      document.removeEventListener('touchend', onTouchEnd);
      document.removeEventListener('dblclick', onGesture);
      window.removeEventListener('wheel', onWheel);
      window.removeEventListener('keydown', onKeyDown);
    };
  }, []);

  const handleUpdateSettings = async (patch: Partial<AppSettings>) => {
    const next = { ...settings, ...patch };
    await db.putSettings(next);
    setSettings(next);
  };

  const handleSavePhotoScanKey = async (key: string) => {
    const trimmed = key.trim();
    await db.putPhotoScanKey(trimmed);
    setPhotoScanKey(trimmed);
  };

  const handleClearPhotoScanKey = async () => {
    await db.clearPhotoScanKey();
    setPhotoScanKey('');
    if (settings.photoScanEnabled) {
      await handleUpdateSettings({ photoScanEnabled: false });
    }
  };

  const handleLogItems = async (entries: Omit<LogEntry, 'id' | 'createdAt'>[]) => {
    const now = Date.now();
    const created: LogEntry[] = entries.map((e, idx) => ({
      ...e,
      id: `log_${now}_${idx}_${Math.random().toString(36).slice(2, 6)}`,
      createdAt: now + idx
    }));
    await Promise.all(created.map((c) => db.putLog(c)));
    setLogs((prev) => [...prev, ...created]);
  };

  const handleUpdateLog = async (updated: LogEntry) => {
    await db.putLog(updated);
    setLogs((prev) => prev.map((l) => (l.id === updated.id ? updated : l)));
  };

  const handleSaveRecipe = async (name: string, items: LogEntry[]) => {
    const recipe: SavedRecipe = {
      id: `rec_${Date.now()}`,
      name,
      items: items.map((i) => ({
        foodId: i.foodId,
        quantity: i.quantity,
        prepStyle: i.prepStyle
      }))
    };
    await db.putRecipe(recipe);
    setRecipes((prev) => [recipe, ...prev]);
  };

  const handleDeleteLog = async (id: string) => {
    await db.deleteLog(id);
    setLogs((prev) => prev.filter((l) => l.id !== id));
  };

  const handleRestoreLogs = async (entries: LogEntry[]) => {
    await Promise.all(entries.map((e) => db.putLog(e)));
    setLogs((prev) => [...prev, ...entries]);
  };

  const handleSetDayStatus = async (date: string, status: DayStatus) => {
    const existing = dayMeta.find((m) => m.date === date);
    const meta: DayMeta = { ...existing, date, status };
    await db.putDayMeta(meta);
    setDayMeta((prev) => [...prev.filter((m) => m.date !== date), meta]);
  };

  const handleUpdateDayMeta = async (date: string, patch: Partial<DayMeta>) => {
    const existing = dayMeta.find((m) => m.date === date) ?? { date, status: 'normal' as const };
    const meta: DayMeta = { ...existing, ...patch, date };
    await db.putDayMeta(meta);
    setDayMeta((prev) => [...prev.filter((m) => m.date !== date), meta]);
  };

  const handleToggleFast = async () => {
    const nextStart = settings.fastingStartAt ? null : Date.now();
    const next = {
      ...settings,
      fastingStartAt: nextStart,
      fastingGoalHours: settings.fastingGoalHours ?? 16
    };
    await db.putSettings(next);
    setSettings(next);
  };

  const handleSetFastingGoal = async (hours: number) => {
    const next = { ...settings, fastingGoalHours: hours };
    await db.putSettings(next);
    setSettings(next);
  };

  const handleLogSuggestion = async (food: FoodItem, grams: number, hour: number) => {
    const m = scaleMacrosByGrams(food, grams, 'standard');
    await handleLogItems([
      {
        date: selectedDate,
        hour,
        foodId: food.id,
        name: food.name,
        unitLabel: `${grams}g`,
        quantity: 1,
        prepStyle: 'standard',
        ...m
      }
    ]);
  };

  const handleCopyDay = async (fromDate: string, toDate: string) => {
    const source = logs.filter((l) => l.date === fromDate);
    if (source.length === 0) return;
    await handleLogItems(
      source.map(({ id: _id, createdAt: _c, ...rest }) => ({ ...rest, date: toDate }))
    );
  };

  const handleCopyHourMeal = async (
    fromDate: string,
    fromHour: number,
    toDate: string,
    toHour: number
  ) => {
    const source = logs.filter((l) => l.date === fromDate && l.hour === fromHour);
    if (source.length === 0) return;
    await handleLogItems(
      source.map(({ id: _id, createdAt: _c, ...rest }) => ({
        ...rest,
        date: toDate,
        hour: toHour
      }))
    );
  };

  const handleSaveWeight = async (entry: WeightEntry) => {
    await db.putWeight(entry);
    setWeights((prev) => [...prev.filter((w) => w.date !== entry.date), entry]);
  };

  const handleAddCustomFood = async (food: FoodItem) => {
    await db.putCustomFood(food);
    setCustomFoods((prev) => [food, ...prev.filter((f) => f.id !== food.id)]);
  };

  const handleDeleteCustomFood = async (id: string) => {
    await db.deleteCustomFood(id);
    setCustomFoods((prev) => prev.filter((f) => f.id !== id));
  };

  const handleDeleteRecipe = async (id: string) => {
    await db.deleteRecipe(id);
    setRecipes((prev) => prev.filter((r) => r.id !== id));
  };

  const handleUpdatePlan = async (next: PlanConfig) => {
    await db.putPlan(next);
    setPlan(next);
  };

  const handleRunCheckIn = async () => {
    const today = toDateKey();
    const est = computeAdaptiveExpenditure(logs, dayMeta, weights, plan, today);
    const trend = computeTrendWeights(weights);
    const refWeight = trend.length > 0 ? trend[trend.length - 1].trendKg : plan.goalWeightKg;
    const targets = computeMacroTargets(est.kcal, plan, refWeight, true);
    const next: PlanConfig = {
      ...plan,
      ...targets,
      estimatedExpenditure: est.kcal,
      expenditureConfidenceRange: est.confidenceRange,
      lastCheckInDate: today
    };
    await handleUpdatePlan(next);
  };

  if (!loaded) {
    return <LoadingScreen />;
  }

  if (!settings.profileCompletedAt) {
    const latestWeight = weights.length > 0
      ? [...weights].sort((a, b) => b.date.localeCompare(a.date))[0].weightKg
      : settings.startWeightKg;
    return (
      <ProfileSetup
        plan={plan}
        initialWeightKg={latestWeight}
        onSave={async (_profile, weightKg, _goalType, nextPlan) => {
          await handleSaveWeight({ date: toDateKey(), weightKg });
          await handleUpdatePlan(nextPlan);
          await handleUpdateSettings({
            profileCompletedAt: Date.now(),
            startWeightKg: settings.startWeightKg ?? weightKg,
            startDate: settings.startDate ?? toDateKey()
          });
        }}
      />
    );
  }

  const navItems = [
    ['dashboard', 'Dashboard', IconDashboard],
    ['log', 'Log', IconLog],
    ['plan', 'Plan', IconPlan],
    ['more', 'More', IconMore]
  ] as const;

  const widthClass =
    (settings.desktopWidth ?? 'wide') === 'focused' ? 'max-w-md' : 'max-w-md md:max-w-5xl';
  const densityClass =
    (settings.layoutDensity ?? 'comfortable') === 'compact' ? 'text-[13px]' : '';

  return (
    <div class={`min-h-screen bg-[var(--bg)] text-[var(--text-primary)] ${densityClass}`}>
      {/* Desktop Top Navigation */}
      <header class="hidden md:block sticky top-0 z-30 bg-[var(--bg)]/95 backdrop-blur border-b border-[var(--border)]">
        <div class={`${widthClass} mx-auto px-6 h-16 flex items-center justify-between gap-4`}>
          <div class="flex items-center gap-2.5">
            <img src="icon.svg" alt="" class="w-6 h-6 rounded-md" />
            <span class="text-[15px] font-semibold tracking-[-0.01em] text-[var(--text-primary)]">
              CALTRACKER
            </span>
          </div>
          <nav class="flex items-center gap-0.5 rounded-[14px] border border-[var(--border)] bg-[var(--surface)]/70 p-1">
            {navItems.map(([id, label, Icon]) => (
              <button
                key={id}
                aria-current={tab === id ? 'page' : undefined}
                onClick={() => {
                  if (id === 'dashboard') setDashboardResetKey((k) => k + 1);
                  setTab(id);
                }}
                class={`h-9 px-3 rounded-[10px] text-[13px] font-medium flex items-center gap-2 transition-colors duration-150 ${
                  tab === id
                    ? 'bg-[var(--surface-raised)] text-[var(--text-primary)] shadow-[inset_0_0_0_1px_var(--border)]'
                    : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
                }`}
              >
                <Icon size={16} />
                <span>{label}</span>
              </button>
            ))}
          </nav>
          <div class="flex items-center gap-2">
            <a
              href="https://github.com/UTKARSHH20/CALTRACKER/releases/latest/download/CALTRACKER-release.apk"
              target="_blank"
              rel="noopener noreferrer"
              class="h-9 px-3 rounded-[10px] border border-[var(--border)] text-[var(--text-primary)] text-[13px] font-medium flex items-center gap-1.5 transition-colors duration-150 hover:border-[var(--border-strong)] hover:bg-[var(--surface-raised)]"
              title="Download Android APK"
            >
              <IconDownload size={14} />
              <span>APK</span>
            </a>
            <button
              onClick={() => setQuickLogHour(new Date().getHours())}
              class="btn btn-primary btn-sm h-9 px-3.5"
            >
              <IconPlus size={15} />
              <span>Log food</span>
            </button>
          </div>
        </div>
      </header>

      <main class={`${widthClass} mx-auto px-4 md:px-6 pt-[calc(1.25rem+env(safe-area-inset-top))] md:pt-8 pb-[calc(6.5rem+env(safe-area-inset-bottom))] md:pb-16`}>
        {/* Keyed on the tab so switching reads as a change of place, not a repaint. */}
        <div key={tab} class="tab-enter">
        {tab === 'dashboard' && (
          <DashboardTab
            logs={logs}
            dayMeta={dayMeta}
            weights={weights}
            plan={plan}
            settings={settings}
            onSaveWeight={handleSaveWeight}
            onUpdateDayMeta={handleUpdateDayMeta}
            onRunCheckIn={handleRunCheckIn}
            onNavigateTab={setTab}
            onOpenQuickLog={() => { setQuickLogTab('search'); setQuickLogHour(new Date().getHours()); }}
            onOpenMess={() => { setQuickLogTab('mess'); setQuickLogHour(new Date().getHours()); }}
            foods={allFoods}
            onLogItems={handleLogItems}
            resetKey={dashboardResetKey}
          />
        )}
        {tab === 'log' && (
          <LogTab
            selectedDate={selectedDate}
            onSelectDate={setSelectedDate}
            logs={logs}
            dayMeta={dayMeta}
            plan={plan}
            allFoods={allFoods}
            settings={settings}
            onUpdateLog={handleUpdateLog}
            onDeleteLog={handleDeleteLog}
            onRestoreLogs={handleRestoreLogs}
            onSaveRecipe={handleSaveRecipe}
            onSetDayStatus={handleSetDayStatus}
            onUpdateDayMeta={handleUpdateDayMeta}
            onToggleFast={handleToggleFast}
            onSetFastingGoal={handleSetFastingGoal}
            onLogSuggestion={handleLogSuggestion}
            onCopyDay={handleCopyDay}
            onCopyHourMeal={handleCopyHourMeal}
            onOpenQuickLog={(h) => { setQuickLogTab('search'); setQuickLogHour(h); }}
          />
        )}
        {tab === 'plan' && (
          <PlanTab
            plan={plan}
            weights={weights}
            onUpdatePlan={handleUpdatePlan}
            onSaveWeight={handleSaveWeight}
            onRunCheckIn={handleRunCheckIn}
          />
        )}
        {tab === 'more' && (
          <MoreTab
            weights={weights}
            customFoods={customFoods}
            plan={plan}
            settings={settings}
            onSaveWeight={handleSaveWeight}
            onAddCustomFood={handleAddCustomFood}
            onDeleteCustomFood={handleDeleteCustomFood}
            onUpdatePlan={handleUpdatePlan}
            onUpdateSettings={handleUpdateSettings}
            onNavigateTab={setTab}
            onReloadAll={loadAll}
            photoScanKey={photoScanKey}
            onSavePhotoScanKey={handleSavePhotoScanKey}
            onClearPhotoScanKey={handleClearPhotoScanKey}
          />
        )}
        </div>
      </main>

      {/* Mobile Bottom Navigation Bar */}
      <nav class="md:hidden fixed bottom-0 inset-x-0 z-40 border-t border-[var(--border)] bg-[var(--bg)]/92 backdrop-blur-xl pb-[env(safe-area-inset-bottom)]">
        <div class="max-w-md mx-auto px-3 h-[68px] flex items-center justify-between">
          {(
            [
              ['dashboard', 'Dashboard', IconDashboard],
              ['log', 'Log', IconLog]
            ] as const
          ).map(([id, label, Icon]) => (
            <button
              key={id}
              aria-current={tab === id ? 'page' : undefined}
              onClick={() => {
                if (id === 'dashboard') setDashboardResetKey((k) => k + 1);
                setTab(id);
              }}
              class={`flex flex-col items-center justify-center gap-1 w-[62px] h-[52px] rounded-[14px] transition-colors duration-150 ${
                tab === id
                  ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                  : 'text-[var(--text-secondary)] active:bg-[var(--surface-raised)]'
              }`}
            >
              <Icon size={18} />
              <span class="text-[11px] font-medium leading-none">{label}</span>
            </button>
          ))}

          <button
            onClick={() => setQuickLogHour(new Date().getHours())}
            class="w-[54px] h-[54px] -mt-3 rounded-[18px] bg-[var(--accent)] text-[var(--accent-ink)] shadow-[0_12px_26px_-10px_rgba(0,0,0,0.75)] flex items-center justify-center transition-transform duration-150 active:scale-[0.96]"
            aria-label="Log food"
          >
            <IconPlus size={20} />
          </button>

          {(
            [
              ['plan', 'Plan', IconPlan],
              ['more', 'More', IconMore]
            ] as const
          ).map(([id, label, Icon]) => (
            <button
              key={id}
              aria-current={tab === id ? 'page' : undefined}
              onClick={() => setTab(id)}
              class={`flex flex-col items-center justify-center gap-1 w-[62px] h-[52px] rounded-[14px] transition-colors duration-150 ${
                tab === id
                  ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                  : 'text-[var(--text-secondary)] active:bg-[var(--surface-raised)]'
              }`}
            >
              <Icon size={18} />
              <span class="text-[11px] font-medium leading-none">{label}</span>
            </button>
          ))}
        </div>
      </nav>

      <QuickLogModal
        isOpen={quickLogHour !== null}
        onClose={() => setQuickLogHour(null)}
        allFoods={allFoods}
        logs={logs}
        recipes={recipes}
        selectedDate={selectedDate}
        initialHour={quickLogHour ?? new Date().getHours()}
        initialTab={quickLogTab}
        onLogItems={handleLogItems}
        settings={settings}
        onUpdateSettings={handleUpdateSettings}
        onAddCustomFood={handleAddCustomFood}
        onDeleteRecipe={handleDeleteRecipe}
        photoScanKey={photoScanKey}
        onSavePhotoScanKey={handleSavePhotoScanKey}
      />

      <ToastHost />
    </div>
  );
}
