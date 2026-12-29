import { useEffect, useState } from 'preact/hooks';
import type {
  AccentColor,
  AppSettings,
  FoodItem,
  GoalType,
  PlanConfig,
  WeightEntry
} from '../types';
import { db, requestPersistentStorage } from '../db/storage';
import { decryptBackupJson, encryptBackupJson, type EncryptedBackupEnvelope } from '../db/crypto';
import { computeMacroTargets } from '../engine/analytics';
import { toDateKey } from '../engine/date';
import { parseNutritionText } from '../engine/nutritionParser';
import { PHOTO_SCAN_DEFAULT_MODEL } from '../engine/photoScan';
import { IconChevronDown, IconClose, IconDownload } from './Icons';
import { Switch } from './Switch';
import { ProfileSetup } from './ProfileSetup';
import { Card, EmptyState, Segmented, fmt } from './ui';

interface Props {
  weights: WeightEntry[];
  customFoods: FoodItem[];
  plan: PlanConfig;
  settings: AppSettings;
  onSaveWeight: (entry: WeightEntry) => void;
  onAddCustomFood: (food: FoodItem) => void;
  onDeleteCustomFood: (id: string) => void;
  onUpdatePlan: (next: PlanConfig) => void;
  onUpdateSettings: (patch: Partial<AppSettings>) => void;
  onNavigateTab: (tab: 'dashboard' | 'log' | 'plan' | 'more') => void;
  onReloadAll: () => void;
  photoScanKey: string;
  onSavePhotoScanKey: (key: string) => Promise<void>;
  onClearPhotoScanKey: () => Promise<void>;
}

const ACCENT_OPTIONS: Array<{ id: AccentColor; label: string; swatch: string }> = [
  { id: 'amber', label: 'Amber', swatch: '#D98B3A' },
  { id: 'sage', label: 'Sage', swatch: '#4E9F76' },
  { id: 'copper', label: 'Copper', swatch: '#C86D4B' },
  { id: 'slate', label: 'Slate', swatch: '#6894C8' }
];

function SectionTitle({ title, hint }: { title: string; hint?: string }) {
  return (
    <div class="pt-2">
      <h2 class="t-headline">{title}</h2>
      {hint && <p class="t-caption mt-0.5">{hint}</p>}
    </div>
  );
}

export function MoreTab({
  weights,
  customFoods,
  plan,
  settings,
  onSaveWeight,
  onAddCustomFood,
  onDeleteCustomFood,
  onUpdatePlan,
  onUpdateSettings,
  onNavigateTab,
  onReloadAll,
  photoScanKey,
  onSavePhotoScanKey,
  onClearPhotoScanKey
}: Props) {
  const [weightDate, setWeightDate] = useState(toDateKey());
  const [weightVal, setWeightVal] = useState('');
  const [passphrase, setPassphrase] = useState('');
  const [statusMsg, setStatusMsg] = useState('');
  const [storageUsage, setStorageUsage] = useState<string | null>(null);
  const [showEditProfile, setShowEditProfile] = useState(false);
  const [showWeightForm, setShowWeightForm] = useState(false);
  const [showFoodForm, setShowFoodForm] = useState(false);
  const [showScanSettings, setShowScanSettings] = useState(false);
  const [scanKeyDraft, setScanKeyDraft] = useState('');
  const [scanKeyReplacing, setScanKeyReplacing] = useState(false);
  const [scanKeyBusy, setScanKeyBusy] = useState(false);

  // Starting state & goal drafts
  const [startWeightInput, setStartWeightInput] = useState(
    settings.startWeightKg ? String(settings.startWeightKg) : ''
  );
  const [startDateInput, setStartDateInput] = useState(settings.startDate ?? toDateKey());
  const [goalWeightInput, setGoalWeightInput] = useState(String(plan.goalWeightKg));

  useEffect(() => {
    setStartWeightInput(settings.startWeightKg ? String(settings.startWeightKg) : '');
  }, [settings.startWeightKg]);

  useEffect(() => {
    if (settings.startDate) setStartDateInput(settings.startDate);
  }, [settings.startDate]);

  useEffect(() => {
    setGoalWeightInput(String(plan.goalWeightKg));
  }, [plan.goalWeightKg]);

  useEffect(() => {
    if (navigator.storage?.estimate) {
      navigator.storage
        .estimate()
        .then(({ usage, quota }) => {
          if (typeof usage === 'number') {
            const usedKb = Math.max(1, Math.round(usage / 1024));
            const quotaMb = quota ? Math.round(quota / (1024 * 1024)) : null;
            setStorageUsage(quotaMb ? `${usedKb} KB of ${quotaMb} MB` : `${usedKb} KB`);
          }
        })
        .catch(() => {});
    }
  }, []);

  // Custom food form
  const [editingFoodId, setEditingFoodId] = useState<string | null>(null);
  const [cfWords, setCfWords] = useState('');
  const [cfName, setCfName] = useState('');
  const [cfNameManual, setCfNameManual] = useState(false);
  const [cfUnit, setCfUnit] = useState('1 serving');
  const [cfGramsPerUnit, setCfGramsPerUnit] = useState('100');
  const [cfKcal, setCfKcal] = useState('');
  const [cfP, setCfP] = useState('');
  const [cfF, setCfF] = useState('');
  const [cfC, setCfC] = useState('');
  const [confirmDeleteFoodId, setConfirmDeleteFoodId] = useState<string | null>(null);

  const handleWeightSubmit = (e: Event) => {
    e.preventDefault();
    const w = Number(weightVal);
    if (!(w > 20 && w < 300)) {
      setStatusMsg('Enter a weight between 20 and 300 kg');
      return;
    }
    onSaveWeight({ date: weightDate, weightKg: Math.round(w * 100) / 100 });
    setWeightVal('');
    setStatusMsg(`Saved ${w} kg for ${weightDate}`);
  };

  const handleCfWordsInput = (val: string) => {
    setCfWords(val);
    const parsed = parseNutritionText(val);
    if (parsed.kcal !== undefined) setCfKcal(String(parsed.kcal));
    if (parsed.protein !== undefined) setCfP(String(parsed.protein));
    if (parsed.fat !== undefined) setCfF(String(parsed.fat));
    if (parsed.carbs !== undefined) setCfC(String(parsed.carbs));
    if (parsed.name && !cfNameManual) setCfName(parsed.name);
    if (parsed.gramsPerUnit !== undefined) setCfGramsPerUnit(String(parsed.gramsPerUnit));
    if (parsed.unitLabel) setCfUnit(parsed.unitLabel);
  };

  const resetCustomFoodForm = () => {
    setEditingFoodId(null);
    setCfWords('');
    setCfName('');
    setCfNameManual(false);
    setCfUnit('1 serving');
    setCfGramsPerUnit('100');
    setCfKcal('');
    setCfP('');
    setCfF('');
    setCfC('');
  };

  const handleCustomFoodSubmit = (e: Event) => {
    e.preventDefault();
    if (!cfName.trim()) return;
    const protein = Number(cfP) || 0;
    const fat = Number(cfF) || 0;
    const carbs = Number(cfC) || 0;
    const kcal = Number(cfKcal) || Math.round(protein * 4 + carbs * 4 + fat * 9);
    const gramsPerUnit = Math.max(1, Number(cfGramsPerUnit) || 100);
    onAddCustomFood({
      id: editingFoodId ?? `custom_${Date.now()}`,
      name: cfName.trim(),
      category: 'pan_indian',
      unitLabel: cfUnit.trim() || '1 serving',
      gramsPerUnit,
      kcal,
      protein,
      fat,
      carbs,
      isCustom: true
    });
    setStatusMsg(editingFoodId ? 'Updated custom food' : 'Added custom food to your library');
    resetCustomFoodForm();
  };

  const startEditCustomFood = (food: FoodItem) => {
    setEditingFoodId(food.id);
    setCfWords('');
    setCfName(food.name);
    setCfNameManual(true);
    setCfUnit(food.unitLabel);
    setCfGramsPerUnit(String(food.gramsPerUnit || 100));
    setCfKcal(String(food.kcal));
    setCfP(String(food.protein));
    setCfF(String(food.fat));
    setCfC(String(food.carbs));
    setShowFoodForm(true);
  };

  const downloadTextFile = (content: string, filename: string, mime: string) => {
    const blob = new Blob([content], { type: mime });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    a.click();
    URL.revokeObjectURL(url);
  };

  const handleExport = async () => {
    const payload = await db.exportBackup();
    const json = JSON.stringify(payload, null, 2);
    const out = passphrase.trim()
      ? JSON.stringify(await encryptBackupJson(json, passphrase.trim()), null, 2)
      : json;
    const filename = `openmycaltracker-backup-${toDateKey()}${passphrase.trim() ? '.enc' : ''}.json`;
    downloadTextFile(out, filename, 'application/json');

    await db.putSettings({ ...settings, lastBackupAt: Date.now() });
    onReloadAll();
    setStatusMsg(passphrase.trim() ? 'Exported AES-GCM encrypted backup' : 'Exported JSON backup');
  };

  const handleExportCsv = async () => {
    const logs = await db.getAllLogs();
    const esc = (v: string | number) => {
      const s = String(v);
      const safe = /^[=+\-@\t\r]/.test(s) ? `'${s}` : s;
      return `"${safe.replace(/"/g, '""')}"`;
    };
    const header = 'date,hour,name,quantity,unit,prep_style,kcal,protein_g,fat_g,carbs_g,fiber_g';
    const rows = logs
      .sort((a, b) => a.date.localeCompare(b.date) || a.hour - b.hour)
      .map((l) =>
        [
          l.date,
          l.hour,
          esc(l.name),
          l.quantity,
          esc(l.unitLabel),
          l.prepStyle,
          l.kcal,
          l.protein,
          l.fat,
          l.carbs,
          l.fiber ?? 0
        ].join(',')
      );
    downloadTextFile(
      [header, ...rows].join('\n'),
      `openmycaltracker-logs-${toDateKey()}.csv`,
      'text/csv;charset=utf-8'
    );
    setStatusMsg(`Exported ${logs.length} log entries as CSV`);
  };

  const handleImport = async (e: Event) => {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      const parsed = JSON.parse(text);
      let plainJson = text;
      if (parsed.encrypted) {
        if (!passphrase.trim()) {
          setStatusMsg('Enter your backup passphrase above before importing');
          return;
        }
        plainJson = await decryptBackupJson(parsed as EncryptedBackupEnvelope, passphrase.trim());
      }
      await db.importBackup(JSON.parse(plainJson));
      onReloadAll();
      setStatusMsg('Backup restored');
    } catch {
      setStatusMsg('Import failed: invalid file or wrong passphrase');
    } finally {
      input.value = '';
    }
  };

  const handleRequestPersistence = async () => {
    const persisted = await requestPersistentStorage();
    onUpdateSettings({ storagePersisted: persisted });
    setStatusMsg(
      persisted
        ? 'Persistent storage enabled on this device'
        : 'Browser kept standard storage (install as PWA to persist)'
    );
  };

  const saveStartingState = (e: Event) => {
    e.preventDefault();
    const sw = Number(startWeightInput);
    const gw = Number(goalWeightInput);
    if (startWeightInput !== '' && !(sw > 25 && sw < 300)) {
      setStatusMsg('Enter a starting weight between 25 and 300 kg');
      return;
    }
    if (!(gw >= 35 && gw <= 300)) {
      setStatusMsg('Enter a goal weight between 35 and 300 kg');
      return;
    }
    onUpdateSettings({
      startWeightKg: startWeightInput !== '' ? Math.round(sw * 10) / 10 : undefined,
      startDate: startDateInput
    });
    if (gw !== plan.goalWeightKg) {
      const targets = computeMacroTargets(plan.estimatedExpenditure, { ...plan, goalWeightKg: gw }, gw, false);
      onUpdatePlan({ ...plan, goalWeightKg: gw, ...targets });
    }
    setStatusMsg('Saved starting state and goals');
  };

  const updateGoalDirection = (goalType: GoalType) => {
    const rateKgPerWeek = goalType === 'lose' ? -0.35 : goalType === 'gain' ? 0.25 : 0;
    const nextPlan: PlanConfig = { ...plan, goalType, rateKgPerWeek };
    const targets = computeMacroTargets(
      nextPlan.estimatedExpenditure,
      nextPlan,
      nextPlan.goalWeightKg,
      false
    );
    onUpdatePlan({ ...nextPlan, ...targets });
  };

  const sortedWeights = [...weights].sort((a, b) => b.date.localeCompare(a.date)).slice(0, 7);
  const latestWeight = sortedWeights[0]?.weightKg ?? null;
  const startDelta =
    settings.startWeightKg && latestWeight !== null
      ? Math.round((latestWeight - settings.startWeightKg) * 10) / 10
      : null;

  const themeMode = settings.themeMode ?? 'dark';
  const accentColor = settings.accentColor ?? 'amber';
  const desktopWidth = settings.desktopWidth ?? 'wide';
  const layoutDensity = settings.layoutDensity ?? 'comfortable';
  const showWeeklyChart = settings.showWeeklyChart ?? true;
  const showFastingTimer = settings.showFastingTimer ?? true;

  return (
    <div class="space-y-4 md:space-y-5">
      <div>
        <p class="eyebrow">
          {settings.photoScanEnabled
            ? 'Data stays here · scanned photos go to Google'
            : 'Everything stays on this device'}
        </p>
        <h1 class="t-title mt-1">Settings</h1>
      </div>

      {statusMsg && (
        <div
          role="status"
          class="fixed bottom-24 md:bottom-6 left-1/2 -translate-x-1/2 z-50 max-w-[calc(100vw-2rem)] text-center px-4 py-2.5 rounded-full bg-[var(--surface-raised)] border border-[var(--border-strong)] text-[var(--accent)] t-caption font-medium shadow-[var(--shadow-2)] animate-[toastIn_var(--dur-2)_var(--ease-out)]"
        >
          {statusMsg}
        </div>
      )}

      {showEditProfile && (
        <ProfileSetup
          plan={plan}
          initialWeightKg={latestWeight ?? settings.startWeightKg}
          isModal
          onCancel={() => setShowEditProfile(false)}
          onSave={(_profile, weightKg, _goalType, nextPlan) => {
            onSaveWeight({ date: toDateKey(), weightKg });
            onUpdatePlan(nextPlan);
            onUpdateSettings({
              profileCompletedAt: settings.profileCompletedAt ?? Date.now()
            });
            setShowEditProfile(false);
            setStatusMsg('Profile updated');
          }}
        />
      )}

      <div class="space-y-4 md:grid md:grid-cols-2 md:gap-5 md:space-y-0 md:items-start">
        <div class="space-y-4">
          <SectionTitle title="Appearance" />
          <Card class="p-5 space-y-4">
            <div class="grid grid-cols-2 gap-3">
              <div>
                <p class="label">Theme</p>
                <Segmented
                  ariaLabel="Theme"
                  value={themeMode}
                  onChange={(m) => onUpdateSettings({ themeMode: m })}
                  options={[
                    { value: 'dark', label: 'Dark' },
                    { value: 'light', label: 'Light' }
                  ]}
                />
              </div>
              <div>
                <p class="label">Density</p>
                <Segmented
                  ariaLabel="Density"
                  value={layoutDensity}
                  onChange={(d) => onUpdateSettings({ layoutDensity: d })}
                  options={[
                    { value: 'comfortable', label: 'Roomy' },
                    { value: 'compact', label: 'Compact' }
                  ]}
                />
              </div>
            </div>

            <div>
              <p class="label">Accent</p>
              <div class="grid grid-cols-4 gap-1.5">
                {ACCENT_OPTIONS.map((opt) => {
                  const active = accentColor === opt.id;
                  return (
                    <button
                      key={opt.id}
                      onClick={() => onUpdateSettings({ accentColor: opt.id })}
                      aria-pressed={active}
                      class={`h-10 rounded-[10px] border text-[12px] font-medium flex items-center justify-center gap-1.5 transition-colors duration-150 ${
                        active
                          ? 'border-[var(--border-strong)] bg-[var(--surface-raised)] text-[var(--text-primary)]'
                          : 'border-[var(--border)] text-[var(--text-secondary)]'
                      }`}
                    >
                      <span
                        class="w-2.5 h-2.5 rounded-full shrink-0"
                        style={{ backgroundColor: opt.swatch }}
                      />
                      <span>{opt.label}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            <div class="hidden md:block">
              <p class="label">Desktop width</p>
              <Segmented
                ariaLabel="Desktop width"
                value={desktopWidth}
                onChange={(w) => onUpdateSettings({ desktopWidth: w })}
                options={[
                  { value: 'focused', label: 'Focused' },
                  { value: 'wide', label: 'Wide' }
                ]}
              />
            </div>

            <div class="pt-2 border-t border-[var(--border)]">
              <Switch
                checked={showWeeklyChart}
                onChange={(checked) => onUpdateSettings({ showWeeklyChart: checked })}
                label="Weekly chart on the dashboard"
              />
              <Switch
                checked={showFastingTimer}
                onChange={(checked) => onUpdateSettings({ showFastingTimer: checked })}
                label="Fasting timer in the log"
              />
            </div>
          </Card>

          <SectionTitle title="Goals" hint="Where you started and where you are going." />
          <form onSubmit={saveStartingState}>
            <Card class="p-5 space-y-4">
              <div class="flex items-center justify-between gap-2">
                <p class="t-caption">
                  {startDelta !== null
                    ? `${startDelta > 0 ? '+' : ''}${startDelta.toFixed(1)} kg since start · ${fmt(plan.targetCalories)} kcal target`
                    : `Target ${fmt(plan.targetCalories)} kcal · ${plan.targetProtein} g protein`}
                </p>
                <button
                  type="button"
                  onClick={() => setShowEditProfile(true)}
                  class="btn btn-ghost btn-sm px-2 text-[var(--accent)] shrink-0"
                >
                  Edit profile
                </button>
              </div>

              <div class="grid grid-cols-2 gap-2.5">
                <div>
                  <label class="label" for="settings-start-weight">
                    Start weight (kg)
                  </label>
                  <input
                    id="settings-start-weight"
                    type="number"
                    inputMode="decimal"
                    step="0.1"
                    placeholder="75"
                    value={startWeightInput}
                    onInput={(e) => setStartWeightInput((e.target as HTMLInputElement).value)}
                    class="field"
                  />
                </div>
                <div>
                  <label class="label" for="settings-goal-weight">
                    Goal weight (kg)
                  </label>
                  <input
                    id="settings-goal-weight"
                    type="number"
                    inputMode="decimal"
                    step="0.5"
                    value={goalWeightInput}
                    onInput={(e) => setGoalWeightInput((e.target as HTMLInputElement).value)}
                    class="field"
                  />
                </div>
                <div class="col-span-2">
                  <label class="label" for="settings-start-date">
                    Start date
                  </label>
                  <input
                    id="settings-start-date"
                    type="date"
                    value={startDateInput}
                    onInput={(e) => setStartDateInput((e.target as HTMLInputElement).value)}
                    class="field"
                  />
                </div>
              </div>

              <Segmented
                ariaLabel="Goal direction"
                value={plan.goalType}
                onChange={(g) => updateGoalDirection(g)}
                options={[
                  { value: 'lose', label: 'Lose' },
                  { value: 'maintain', label: 'Maintain' },
                  { value: 'gain', label: 'Gain' }
                ]}
              />

              <div class="flex items-center justify-between gap-2">
                <button
                  type="button"
                  onClick={() => onNavigateTab('plan')}
                  class="btn btn-ghost btn-sm px-2 text-[var(--accent)]"
                >
                  Open full plan
                </button>
                <button type="submit" class="btn btn-secondary btn-sm">
                  Save goals
                </button>
              </div>
            </Card>
          </form>
        </div>

        <div class="space-y-4">
          <SectionTitle title="Data" hint="Backups are the only copy. Export weekly." />
          <Card class="p-5 space-y-3">
            <div class="flex items-center justify-between gap-2">
              <p class="t-caption">
                Last backup{' '}
                <span class="text-[var(--text-primary)] font-medium">
                  {settings.lastBackupAt
                    ? new Date(settings.lastBackupAt).toLocaleDateString('en-IN')
                    : 'never'}
                </span>
              </p>
              {!settings.storagePersisted && (
                <button onClick={handleRequestPersistence} class="btn btn-ghost btn-sm px-2 text-[var(--accent)]">
                  Protect storage
                </button>
              )}
            </div>

            <div>
              <label class="label" for="settings-passphrase">
                Passphrase (optional, encrypts the file)
              </label>
              <input
                id="settings-passphrase"
                type="password"
                placeholder="Leave empty for plain JSON"
                value={passphrase}
                onInput={(e) => setPassphrase((e.target as HTMLInputElement).value)}
                class="field"
              />
            </div>

            <div class="grid grid-cols-3 gap-2">
              <button onClick={handleExport} class="btn btn-secondary">
                Export JSON
              </button>
              <button onClick={handleExportCsv} class="btn btn-secondary">
                Export CSV
              </button>
              <label class="btn btn-secondary cursor-pointer">
                Import JSON
                <input type="file" accept=".json,application/json" onChange={handleImport} class="sr-only" />
              </label>
            </div>

            <div class="pt-3 mt-1 border-t border-[var(--border)] space-y-1.5">
              {[
                ['Storage', storageUsage ?? 'on this device'],
                ['Permissions', 'None'],
                ['Tracking', 'None'],
                ['Durability', settings.storagePersisted ? 'Protected' : 'Standard']
              ].map(([k, v]) => (
                <div key={k} class="flex items-center justify-between gap-3">
                  <span class="t-caption">{k}</span>
                  <span class="t-caption text-[var(--text-primary)] tabular-nums text-right">{v}</span>
                </div>
              ))}
            </div>
            <p class="t-caption text-[var(--text-muted)]">
              Data lives in this browser only. On iPhone a Home Screen app keeps separate data from
              Safari tabs, so export before switching.
            </p>
          </Card>

          <SectionTitle title="Tools" />
          <Card class="overflow-hidden">
            <button
              onClick={() => setShowScanSettings((v) => !v)}
              aria-expanded={showScanSettings}
              class="w-full flex items-center justify-between gap-3 px-5 py-4 text-left"
            >
              <span class="min-w-0">
                <span class="t-body font-medium block">Photo scan</span>
                <span class="t-caption block mt-0.5">
                  {!settings.photoScanEnabled
                    ? 'Off · no photo leaves this device'
                    : photoScanKey
                      ? 'On · your key is saved on this device'
                      : 'On · add your key to use it'}
                </span>
              </span>
              <IconChevronDown
                size={16}
                class={`shrink-0 text-[var(--text-muted)] transition-transform duration-200 ${showScanSettings ? 'rotate-180' : ''}`}
              />
            </button>
            {showScanSettings && (
              <div class="px-5 pb-5 pt-1 space-y-3 border-t border-[var(--border)]">
                <Switch
                  checked={settings.photoScanEnabled ?? false}
                  onChange={(checked) => onUpdateSettings({ photoScanEnabled: checked })}
                  label="Read foods from a photo"
                />
                <p class="t-caption">
                  When this is on and you use it, the photo you pick is sent to Google's Gemini API
                  with your own key, so that one photo leaves this device. Nothing else does: logs,
                  weights and foods stay here. The model only names the food and guesses the
                  portion; the numbers are matched to your food table, everything is shown to you
                  first, and nothing is logged until you confirm.
                </p>

                {photoScanKey ? (
                  <div class="space-y-2">
                    <p class="t-caption text-[var(--accent)]">A key is saved on this device.</p>
                    <div class="flex flex-wrap gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          setScanKeyDraft('');
                          setScanKeyReplacing(true);
                        }}
                        class="btn btn-secondary btn-sm"
                      >
                        Replace key
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          void onClearPhotoScanKey().then(() => setStatusMsg('Photo scan key removed'));
                        }}
                        class="btn btn-ghost btn-sm text-[var(--danger)]"
                      >
                        Remove key
                      </button>
                    </div>
                  </div>
                ) : null}

                {(!photoScanKey || scanKeyReplacing) && (
                  <div class="space-y-2">
                    <label class="label" for="scan-key">
                      Google AI Studio API key
                    </label>
                    <input
                      id="scan-key"
                      type="password"
                      autocomplete="off"
                      placeholder="Paste your key"
                      value={scanKeyDraft}
                      onInput={(e) => setScanKeyDraft((e.target as HTMLInputElement).value)}
                      class="field field-sm"
                    />
                    <div class="flex flex-wrap gap-2">
                      <button
                        type="button"
                        disabled={scanKeyBusy || !scanKeyDraft.trim()}
                        onClick={() => {
                          setScanKeyBusy(true);
                          void onSavePhotoScanKey(scanKeyDraft)
                            .then(() => {
                              setScanKeyDraft('');
                              setScanKeyReplacing(false);
                              setStatusMsg('Photo scan key saved');
                            })
                            .finally(() => setScanKeyBusy(false));
                        }}
                        class="btn btn-primary btn-sm"
                      >
                        {scanKeyBusy ? 'Saving' : 'Save key'}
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
                  </div>
                )}

                <div>
                  <label class="label" for="scan-model">
                    Model
                  </label>
                  <input
                    id="scan-model"
                    type="text"
                    value={settings.photoScanModel ?? ''}
                    placeholder={PHOTO_SCAN_DEFAULT_MODEL}
                    onInput={(e) =>
                      onUpdateSettings({ photoScanModel: (e.target as HTMLInputElement).value })
                    }
                    class="field field-sm"
                  />
                  <p class="t-caption text-[var(--text-muted)] mt-1">
                    Leave it empty for {PHOTO_SCAN_DEFAULT_MODEL}.
                  </p>
                </div>

                <p class="t-caption text-[var(--text-muted)]">
                  The key is stored in this browser, never written into a backup file, and never
                  sent anywhere except Google, as the request header.
                </p>
              </div>
            )}
          </Card>

          <Card class="overflow-hidden">
            <button
              onClick={() => setShowWeightForm((v) => !v)}
              aria-expanded={showWeightForm}
              class="w-full flex items-center justify-between gap-3 px-5 py-4 text-left"
            >
              <span class="min-w-0">
                <span class="t-body font-medium block">Log scale weight</span>
                <span class="t-caption block mt-0.5">
                  {sortedWeights.length > 0
                    ? `Last ${sortedWeights[0].weightKg} kg on ${sortedWeights[0].date.slice(5)}`
                    : 'No weigh-ins yet'}
                </span>
              </span>
              <IconChevronDown
                size={16}
                class={`shrink-0 text-[var(--text-muted)] transition-transform duration-200 ${showWeightForm ? 'rotate-180' : ''}`}
              />
            </button>
            {showWeightForm && (
              <form onSubmit={handleWeightSubmit} class="px-5 pb-5 pt-1 space-y-3 border-t border-[var(--border)]">
                <div class="grid grid-cols-2 gap-2.5">
                  <div>
                    <label class="label" for="weight-date">
                      Date
                    </label>
                    <input
                      id="weight-date"
                      type="date"
                      value={weightDate}
                      onInput={(e) => setWeightDate((e.target as HTMLInputElement).value)}
                      class="field field-sm"
                    />
                  </div>
                  <div>
                    <label class="label" for="weight-value">
                      Weight (kg)
                    </label>
                    <input
                      id="weight-value"
                      type="number"
                      inputMode="decimal"
                      step="0.1"
                      placeholder="72.5"
                      value={weightVal}
                      onInput={(e) => setWeightVal((e.target as HTMLInputElement).value)}
                      class="field field-sm"
                    />
                  </div>
                </div>
                <button type="submit" class="btn btn-primary btn-block">
                  Save weigh-in
                </button>
                {sortedWeights.length > 0 && (
                  <div class="flex flex-wrap gap-1.5">
                    {sortedWeights.map((w) => (
                      <span key={w.date} class="chip cursor-default tabular-nums">
                        {w.date.slice(5)} · {w.weightKg} kg
                      </span>
                    ))}
                  </div>
                )}
              </form>
            )}
          </Card>

          <Card class="overflow-hidden">
            <button
              onClick={() => setShowFoodForm((v) => !v)}
              aria-expanded={showFoodForm}
              class="w-full flex items-center justify-between gap-3 px-5 py-4 text-left"
            >
              <span class="min-w-0">
                <span class="t-body font-medium block">My foods</span>
                <span class="t-caption block mt-0.5">
                  {customFoods.length === 0
                    ? 'Add a food that is not in the library'
                    : `${customFoods.length} saved to this device`}
                </span>
              </span>
              <IconChevronDown
                size={16}
                class={`shrink-0 text-[var(--text-muted)] transition-transform duration-200 ${showFoodForm ? 'rotate-180' : ''}`}
              />
            </button>

            {showFoodForm && (
              <form onSubmit={handleCustomFoodSubmit} class="px-5 pb-5 pt-1 space-y-3 border-t border-[var(--border)]">
                <div>
                  <label class="label" for="cf-words">
                    Quick fill with words
                  </label>
                  <textarea
                    id="cf-words"
                    rows={2}
                    placeholder="Chicken breast 100g: 165 calories, 31g protein, 3.6g fat, 0g carbs"
                    value={cfWords}
                    onInput={(e) => handleCfWordsInput((e.target as HTMLTextAreaElement).value)}
                    class="field h-auto py-2.5 resize-none leading-relaxed"
                  />
                </div>
                <div class="grid grid-cols-3 gap-2">
                  <div class="col-span-2">
                    <label class="label" for="cf-name">
                      Name
                    </label>
                    <input
                      id="cf-name"
                      type="text"
                      placeholder="Mom's sambar"
                      value={cfName}
                      onInput={(e) => {
                        const v = (e.target as HTMLInputElement).value;
                        setCfName(v);
                        setCfNameManual(v.trim().length > 0);
                      }}
                      class="field field-sm"
                    />
                  </div>
                  <div>
                    <label class="label" for="cf-grams">
                      Grams / unit
                    </label>
                    <input
                      id="cf-grams"
                      type="number"
                      inputMode="numeric"
                      min="1"
                      placeholder="100"
                      value={cfGramsPerUnit}
                      onInput={(e) => setCfGramsPerUnit((e.target as HTMLInputElement).value)}
                      class="field field-sm"
                    />
                  </div>
                </div>
                <div>
                  <label class="label" for="cf-unit">
                    Serving label
                  </label>
                  <input
                    id="cf-unit"
                    type="text"
                    placeholder="1 katori"
                    value={cfUnit}
                    onInput={(e) => setCfUnit((e.target as HTMLInputElement).value)}
                    class="field field-sm"
                  />
                </div>
                <div class="grid grid-cols-4 gap-2">
                  {[
                    { id: 'cf-kcal', label: 'kcal', value: cfKcal, set: setCfKcal },
                    { id: 'cf-p', label: 'P (g)', value: cfP, set: setCfP },
                    { id: 'cf-f', label: 'F (g)', value: cfF, set: setCfF },
                    { id: 'cf-c', label: 'C (g)', value: cfC, set: setCfC }
                  ].map((f) => (
                    <div key={f.id}>
                      <label class="label" for={f.id}>
                        {f.label}
                      </label>
                      <input
                        id={f.id}
                        type="number"
                        inputMode="decimal"
                        placeholder="0"
                        value={f.value}
                        onInput={(e) => f.set((e.target as HTMLInputElement).value)}
                        class="field field-sm"
                      />
                    </div>
                  ))}
                </div>
                <div class="flex gap-2">
                  {editingFoodId && (
                    <button
                      type="button"
                      onClick={() => {
                        resetCustomFoodForm();
                        setShowFoodForm(false);
                      }}
                      class="btn btn-secondary btn-sm"
                    >
                      Cancel
                    </button>
                  )}
                  <button
                    type="submit"
                    disabled={!cfName.trim() || (!cfKcal && !cfP && !cfF && !cfC)}
                    class="btn btn-primary btn-sm flex-1"
                  >
                    {editingFoodId ? 'Update food' : 'Save to My Foods'}
                  </button>
                </div>

                {customFoods.length > 0 && (
                  <div class="pt-2 space-y-1.5">
                    {customFoods.map((food) => (
                      <div
                        key={food.id}
                        class="flex items-center justify-between gap-2 rounded-[12px] border border-[var(--border)] bg-[var(--surface-sunken)] px-3 py-2"
                      >
                        <button
                          type="button"
                          onClick={() => startEditCustomFood(food)}
                          class="min-w-0 flex-1 text-left py-1"
                        >
                          <span class="t-body font-medium block truncate">{food.name}</span>
                          <span class="t-caption block tabular-nums">
                            {fmt(food.kcal)} kcal · {food.unitLabel} · tap to edit
                          </span>
                        </button>
                        {confirmDeleteFoodId === food.id ? (
                          <button
                            type="button"
                            onClick={() => {
                              onDeleteCustomFood(food.id);
                              if (editingFoodId === food.id) setEditingFoodId(null);
                              setConfirmDeleteFoodId(null);
                              setStatusMsg(`Removed ${food.name}`);
                            }}
                            class="btn btn-sm shrink-0 bg-[var(--danger)] text-white border-transparent"
                          >
                            Remove
                          </button>
                        ) : (
                          <button
                            type="button"
                            onClick={() => {
                              setConfirmDeleteFoodId(food.id);
                              window.setTimeout(() => {
                                setConfirmDeleteFoodId((curr) => (curr === food.id ? null : curr));
                              }, 3000);
                            }}
                            class="icon-btn w-9 h-9 hover:text-[var(--danger)] shrink-0"
                            aria-label={`Delete ${food.name}`}
                          >
                            <IconClose size={14} />
                          </button>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </form>
            )}
          </Card>

          <SectionTitle title="Android app" />
          <Card class="p-5 space-y-3">
            <p class="t-caption">
              Install CALTRACKER on Android. Logs, weights and custom foods stay on the phone.
            </p>
            <div class="flex flex-wrap gap-2">
              <a
                href="https://github.com/UTKARSHH20/CALTRACKER/releases/latest/download/CALTRACKER-release.apk"
                target="_blank"
                rel="noopener noreferrer"
                class="btn btn-primary btn-sm"
              >
                <IconDownload size={14} />
                <span>Download APK</span>
              </a>
              <a
                href="https://github.com/UTKARSHH20/CALTRACKER/releases/latest"
                target="_blank"
                rel="noopener noreferrer"
                class="btn btn-secondary btn-sm"
              >
                All releases
              </a>
            </div>
            <p class="t-caption text-[var(--text-muted)]">
              Move data across by exporting JSON here and importing it in the Android app.
            </p>
          </Card>

          {customFoods.length === 0 && weights.length === 0 && (
            <EmptyState
              title="Nothing custom yet"
              body="Your own foods and weigh-ins will collect here once you add them."
            />
          )}

          <footer class="pt-1 pb-6 text-center t-caption text-[var(--text-muted)]">
            © 2026 CALTRACKER · MIT licensed · based on OpenMyCalTracker by{' '}
            <a
              href="https://github.com/onlynaren?tab=repositories"
              target="_blank"
              rel="noopener noreferrer"
              class="text-[var(--text-secondary)] font-medium hover:text-[var(--accent)] transition-colors duration-150"
            >
              @onlynaren
            </a>
          </footer>
        </div>
      </div>
    </div>
  );
}
