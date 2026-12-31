import { useEffect, useState } from 'preact/hooks';
import type { PlanConfig, UserProfile, WeightEntry } from '../types';
import { DEFAULT_PROFILE } from '../db/storage';
import {
  computeBaselineExpenditure,
  computeBmr,
  computeMacroTargets,
  computeTrendWeights
} from '../engine/analytics';
import { toDateKey } from '../engine/date';
import { Switch } from './Switch';
import { Card, Meter, Segmented, fmt } from './ui';
import { IconChevronDown } from './Icons';

interface Props {
  plan: PlanConfig;
  weights: WeightEntry[];
  onUpdatePlan: (next: PlanConfig) => void;
  onSaveWeight: (entry: WeightEntry) => Promise<void> | void;
  onRunCheckIn: () => void;
}

export function PlanTab({ plan, weights, onUpdatePlan, onSaveWeight, onRunCheckIn }: Props) {
  const trendPoints = computeTrendWeights(weights);
  const latestScale =
    weights.length > 0 ? [...weights].sort((a, b) => b.date.localeCompare(a.date))[0].weightKg : null;
  const currentTrend =
    trendPoints.length > 0
      ? trendPoints[trendPoints.length - 1].trendKg
      : (latestScale ?? plan.goalWeightKg + 2);

  const [weightInput, setWeightInput] = useState<string>((latestScale ?? currentTrend).toFixed(1));
  const [savedWeightToast, setSavedWeightToast] = useState<string | null>(null);
  const [programOpen, setProgramOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);

  useEffect(() => {
    if (latestScale !== null) {
      setWeightInput(latestScale.toFixed(1));
    }
  }, [latestScale]);

  const estWeeks =
    plan.goalType === 'maintain' || Math.abs(plan.rateKgPerWeek) < 0.05
      ? 0
      : Math.max(
          1,
          Math.ceil(Math.abs(plan.goalWeightKg - currentTrend) / Math.abs(plan.rateKgPerWeek))
        );

  const profile: UserProfile = plan.profile ?? DEFAULT_PROFILE;
  const [ageInput, setAgeInput] = useState<string>(String(profile.age));
  const [heightInput, setHeightInput] = useState<string>(String(profile.heightCm));
  const [goalWeightInput, setGoalWeightInput] = useState<string>(String(plan.goalWeightKg));
  const [manualCalInput, setManualCalInput] = useState<string>(
    String(plan.manualCalories ?? plan.targetCalories)
  );

  useEffect(() => {
    setAgeInput(String(profile.age));
  }, [profile.age]);

  useEffect(() => {
    setHeightInput(String(profile.heightCm));
  }, [profile.heightCm]);

  useEffect(() => {
    setGoalWeightInput(String(plan.goalWeightKg));
  }, [plan.goalWeightKg]);

  useEffect(() => {
    setManualCalInput(String(plan.manualCalories ?? plan.targetCalories));
  }, [plan.manualCalories, plan.targetCalories]);

  const bmr = computeBmr(profile, currentTrend);
  const baselineTdee = computeBaselineExpenditure(profile, currentTrend);

  const updateWithRecalc = (patch: Partial<PlanConfig>, overrideWeight?: number) => {
    const refW = overrideWeight ?? currentTrend;
    const merged: PlanConfig = { ...plan, ...patch };
    const nextExp = merged.profile
      ? computeBaselineExpenditure(merged.profile, refW)
      : merged.estimatedExpenditure;
    const targets = computeMacroTargets(nextExp, merged, refW, false);
    onUpdatePlan({ ...merged, estimatedExpenditure: nextExp, ...targets });
  };

  const updateProfile = (patch: Partial<UserProfile>) => {
    const nextProfile: UserProfile = { ...profile, ...patch };
    updateWithRecalc({ profile: nextProfile });
  };

  const handleSaveCurrentWeight = async (e: Event) => {
    e.preventDefault();
    const w = Math.round(Number(weightInput) * 100) / 100;
    if (!(w > 25 && w < 300)) return;
    await onSaveWeight({ date: toDateKey(), weightKg: w });
    updateWithRecalc({}, w);
    setSavedWeightToast(`Saved ${w.toFixed(1)} kg and updated diet targets`);
    setTimeout(() => setSavedWeightToast(null), 2500);
  };

  const recommendedProtein: PlanConfig['proteinLevel'] =
    profile.workoutType === 'strength' || profile.workoutType === 'mixed'
      ? plan.goalType === 'lose'
        ? 'high'
        : 'moderate'
      : 'moderate';

  const recommendedRate =
    plan.goalType === 'maintain'
      ? 0
      : plan.goalType === 'lose'
        ? -Math.min(0.6, Math.max(0.25, Math.round(currentTrend * 0.005 * 20) / 20))
        : profile.trainingExperience === 'beginner'
          ? 0.35
          : profile.trainingExperience === 'intermediate'
            ? 0.25
            : 0.15;

  const applyCoachPreset = () => {
    updateWithRecalc({
      style: 'coached',
      proteinLevel: recommendedProtein,
      rateKgPerWeek: recommendedRate,
      diet: profile.workoutType === 'cardio' ? 'balanced' : plan.diet
    });
    setSavedWeightToast('Applied the personal coach preset');
    setTimeout(() => setSavedWeightToast(null), 2500);
  };

  const delta = Math.abs(plan.goalWeightKg - currentTrend);
  const progressPct =
    plan.goalType === 'maintain' || delta < 0.1 ? 100 : Math.min(100, Math.max(4, 100 - (delta / 10) * 100));

  return (
    <div class="space-y-4 md:space-y-5">
      <div class="flex items-end justify-between gap-3">
        <div>
          <p class="eyebrow">Your program</p>
          <h1 class="t-title mt-1">Plan</h1>
        </div>
        <button
          onClick={() => {
            onRunCheckIn();
            setSavedWeightToast('Weekly check-in complete, targets updated');
            setTimeout(() => setSavedWeightToast(null), 2500);
          }}
          class="btn btn-primary btn-sm shrink-0"
        >
          Check in
        </button>
      </div>

      {savedWeightToast && (
        <div
          role="status"
          class="fixed bottom-24 md:bottom-6 left-1/2 -translate-x-1/2 z-50 max-w-[calc(100vw-2rem)] text-center px-4 py-2.5 rounded-full bg-[var(--surface-raised)] border border-[var(--border-strong)] text-[var(--accent)] t-caption font-medium shadow-[var(--shadow-2)] animate-[toastIn_var(--dur-2)_var(--ease-out)]"
        >
          {savedWeightToast}
        </div>
      )}

      {/* Targets: the answer the whole screen exists to give */}
      <Card hero class="p-5 md:p-6">
        <div class="flex items-center justify-between gap-2">
          <p class="eyebrow">Daily targets</p>
          <span class="t-caption tabular-nums">
            {plan.lastCheckInDate ? `Checked in ${plan.lastCheckInDate}` : 'Not checked in yet'}
          </span>
        </div>
        <div class="grid grid-cols-2 sm:grid-cols-4 gap-4 mt-3">
          {[
            { label: 'Calories', value: `${fmt(plan.targetCalories)}`, unit: 'kcal', color: 'var(--text-primary)' },
            { label: 'Protein', value: `${plan.targetProtein}`, unit: 'g', color: 'var(--macro-protein)' },
            { label: 'Fat', value: `${plan.targetFat}`, unit: 'g', color: 'var(--macro-fat)' },
            { label: 'Carbs', value: `${plan.targetCarbs}`, unit: 'g', color: 'var(--macro-carbs)' }
          ].map((t) => (
            <div key={t.label}>
              <p class="t-display" style={{ color: t.color }}>
                {t.value}
                <span class="t-sub font-normal ml-1">{t.unit}</span>
              </p>
              <p class="eyebrow-sm mt-1">{t.label}</p>
            </div>
          ))}
        </div>
        <p class="t-caption mt-4 pt-3 border-t border-[var(--border)]">
          {plan.style === 'coached'
            ? `Coached: ${plan.estimatedExpenditure} kcal burn estimate, ${plan.goalType === 'lose' ? 'deficit' : plan.goalType === 'gain' ? 'surplus' : 'maintenance'} at ${Math.abs(plan.rateKgPerWeek).toFixed(2)} kg/week.`
            : `Manual: you set ${plan.manualCalories ?? plan.targetCalories} kcal directly.`}
        </p>
      </Card>

      {/* Goal */}
      <Card class="p-5 space-y-4">
        <div class="flex items-baseline justify-between gap-2">
          <h2 class="t-headline">Goal</h2>
          <span class="t-caption tabular-nums">
            {estWeeks > 0 ? `~${estWeeks} weeks to go` : 'maintenance'}
          </span>
        </div>

        <div class="grid grid-cols-3 gap-3">
          <div>
            <p class="eyebrow-sm">Now</p>
            <p class="t-headline mt-1 tabular-nums">{currentTrend.toFixed(1)} kg</p>
          </div>
          <div>
            <p class="eyebrow-sm">Goal</p>
            <p class="t-headline mt-1 tabular-nums">{plan.goalWeightKg.toFixed(1)} kg</p>
          </div>
          <div>
            <p class="eyebrow-sm">Difference</p>
            <p class="t-headline mt-1 tabular-nums">
              {plan.goalType === 'maintain' ? '—' : `${delta.toFixed(1)} kg`}
            </p>
          </div>
        </div>
        <Meter value={progressPct} max={100} color="var(--accent)" height={6} label="Progress toward goal weight" />

        <form onSubmit={handleSaveCurrentWeight} class="flex items-end gap-2">
          <div class="flex-1">
            <label class="label" for="plan-weight">
              Today&apos;s weight (kg)
            </label>
            <input
              id="plan-weight"
              type="number"
              step="0.1"
              min="25"
              max="300"
              inputMode="decimal"
              value={weightInput}
              onInput={(e) => setWeightInput((e.target as HTMLInputElement).value)}
              class="field"
            />
          </div>
          <button type="submit" class="btn btn-primary shrink-0">
            Save
          </button>
        </form>

        <div>
          <label class="label" for="plan-goal-weight">
            Goal weight (kg)
          </label>
          <input
            id="plan-goal-weight"
            type="number"
            inputMode="decimal"
            step="0.5"
            value={goalWeightInput}
            onInput={(e) => {
              const raw = (e.target as HTMLInputElement).value;
              setGoalWeightInput(raw);
              const n = Number(raw);
              if (raw !== '' && !Number.isNaN(n) && n >= 35 && n <= 300) {
                updateWithRecalc({ goalWeightKg: n });
              }
            }}
            onBlur={() => {
              const n = Number(goalWeightInput);
              const clamped =
                goalWeightInput === '' || Number.isNaN(n)
                  ? plan.goalWeightKg
                  : Math.max(35, Math.min(300, n));
              setGoalWeightInput(String(clamped));
              if (clamped !== plan.goalWeightKg) updateWithRecalc({ goalWeightKg: clamped });
            }}
            class="field"
          />
        </div>

        <div>
          <p class="label">Direction</p>
          <Segmented
            ariaLabel="Goal direction"
            value={plan.goalType}
            onChange={(g) =>
              updateWithRecalc({
                goalType: g,
                rateKgPerWeek: g === 'lose' ? -0.35 : g === 'gain' ? 0.25 : 0
              })
            }
            options={[
              { value: 'lose', label: 'Lose' },
              { value: 'maintain', label: 'Maintain' },
              { value: 'gain', label: 'Gain' }
            ]}
          />
        </div>

        {plan.goalType !== 'maintain' && (
          <div>
            <div class="flex justify-between items-baseline mb-1">
              <label class="label mb-0" for="plan-rate">
                Rate
              </label>
              <span class="t-caption tabular-nums">
                {plan.rateKgPerWeek > 0 ? '+' : ''}
                {plan.rateKgPerWeek.toFixed(2)} kg / week
              </span>
            </div>
            <input
              id="plan-rate"
              type="range"
              min={plan.goalType === 'lose' ? -0.8 : 0.1}
              max={plan.goalType === 'lose' ? -0.1 : 0.6}
              step="0.05"
              value={plan.rateKgPerWeek}
              onInput={(e) =>
                updateWithRecalc({ rateKgPerWeek: Number((e.target as HTMLInputElement).value) })
              }
              class="w-full accent-[var(--accent)] h-8"
            />
          </div>
        )}
      </Card>

      {/* Coach note */}
      <Card class="p-5 space-y-3">
        <div class="flex items-center justify-between gap-2">
          <h2 class="t-headline">Personal coach</h2>
          <button onClick={applyCoachPreset} class="btn btn-soft btn-sm">
            Apply preset
          </button>
        </div>
        <p class="t-sub">
          At <strong class="font-semibold text-[var(--text-primary)]">{currentTrend.toFixed(1)} kg</strong>{' '}
          ({profile.trainingExperience} {profile.workoutType === 'none' ? 'lifestyle' : `${profile.workoutType} training`}),
          your estimated burn is{' '}
          <strong class="font-semibold text-[var(--text-primary)]">{baselineTdee} kcal/day</strong>.{' '}
          {plan.goalType === 'lose'
            ? `Aim for ${recommendedRate.toFixed(2)} kg/week with ${recommendedProtein} protein to keep lean mass.`
            : plan.goalType === 'gain'
              ? `Aim for +${recommendedRate.toFixed(2)} kg/week to build muscle with minimal fat gain.`
              : `Maintain near ${baselineTdee} kcal/day with steady protein.`}
        </p>
        <p class="t-caption">
          South Indian tip: hit {plan.targetProtein} g protein with pesarattu, egg bhurji, chicken
          curry, paneer or soya chunks. Keep rice to one or two katoris and choose Home oil on dosas.
        </p>
      </Card>

      {/* Profile */}
      <Card class="overflow-hidden">
        <button
          onClick={() => setProfileOpen((v) => !v)}
          aria-expanded={profileOpen}
          class="w-full flex items-center justify-between gap-3 px-5 py-4 text-left"
        >
          <span class="min-w-0">
            <span class="t-headline block">Profile and training</span>
            <span class="t-caption block mt-0.5 tabular-nums">
              {profile.sex === 'male' ? 'Male' : 'Female'} · {profile.age} yrs · {profile.heightCm} cm ·{' '}
              {profile.activityLevel} · {bmr} kcal resting
            </span>
          </span>
          <IconChevronDown
            size={16}
            class={`shrink-0 text-[var(--text-muted)] transition-transform duration-200 ${profileOpen ? 'rotate-180' : ''}`}
          />
        </button>

        {profileOpen && (
          <div class="px-5 pb-5 pt-1 space-y-4 border-t border-[var(--border)]">
            <div class="grid grid-cols-2 gap-3">
              <div>
                <p class="label">Sex</p>
                <Segmented
                  ariaLabel="Sex"
                  value={profile.sex}
                  onChange={(s) => updateProfile({ sex: s })}
                  options={[
                    { value: 'male', label: 'Male' },
                    { value: 'female', label: 'Female' }
                  ]}
                />
              </div>
              <div class="grid grid-cols-2 gap-2">
                <div>
                  <label class="label" for="plan-age">
                    Age
                  </label>
                  <input
                    id="plan-age"
                    type="number"
                    inputMode="numeric"
                    min="13"
                    max="95"
                    value={ageInput}
                    onInput={(e) => {
                      const raw = (e.target as HTMLInputElement).value;
                      setAgeInput(raw);
                      const n = Number(raw);
                      if (raw !== '' && !Number.isNaN(n) && n >= 13 && n <= 95) {
                        updateProfile({ age: Math.round(n) });
                      }
                    }}
                    onBlur={() => {
                      const n = Number(ageInput);
                      const clamped =
                        ageInput === '' || Number.isNaN(n)
                          ? profile.age
                          : Math.max(13, Math.min(95, Math.round(n)));
                      setAgeInput(String(clamped));
                      if (clamped !== profile.age) updateProfile({ age: clamped });
                    }}
                    class="field field-sm"
                  />
                </div>
                <div>
                  <label class="label" for="plan-height">
                    Height
                  </label>
                  <input
                    id="plan-height"
                    type="number"
                    inputMode="numeric"
                    min="110"
                    max="230"
                    value={heightInput}
                    onInput={(e) => {
                      const raw = (e.target as HTMLInputElement).value;
                      setHeightInput(raw);
                      const n = Number(raw);
                      if (raw !== '' && !Number.isNaN(n) && n >= 110 && n <= 230) {
                        updateProfile({ heightCm: Math.round(n) });
                      }
                    }}
                    onBlur={() => {
                      const n = Number(heightInput);
                      const clamped =
                        heightInput === '' || Number.isNaN(n)
                          ? profile.heightCm
                          : Math.max(110, Math.min(230, Math.round(n)));
                      setHeightInput(String(clamped));
                      if (clamped !== profile.heightCm) updateProfile({ heightCm: clamped });
                    }}
                    class="field field-sm"
                  />
                </div>
              </div>
            </div>

            <div>
              <p class="label">Workouts per week</p>
              <Segmented
                ariaLabel="Activity level"
                value={profile.activityLevel}
                onChange={(v) => updateProfile({ activityLevel: v })}
                options={[
                  { value: 'sedentary', label: '0' },
                  { value: 'light', label: '1–2' },
                  { value: 'moderate', label: '3–4' },
                  { value: 'active', label: '5–6' },
                  { value: 'athlete', label: 'Daily' }
                ]}
              />
            </div>

            <div>
              <p class="label">Workout type</p>
              <Segmented
                ariaLabel="Workout type"
                value={profile.workoutType}
                onChange={(v) => updateProfile({ workoutType: v })}
                options={[
                  { value: 'strength', label: 'Strength' },
                  { value: 'cardio', label: 'Cardio' },
                  { value: 'mixed', label: 'Mixed' },
                  { value: 'none', label: 'None' }
                ]}
              />
            </div>

            <div>
              <p class="label">Experience</p>
              <Segmented
                ariaLabel="Training experience"
                value={profile.trainingExperience}
                onChange={(v) => updateProfile({ trainingExperience: v })}
                options={[
                  { value: 'beginner', label: 'Beginner' },
                  { value: 'intermediate', label: 'Intermediate' },
                  { value: 'advanced', label: 'Advanced' }
                ]}
              />
            </div>

            <div>
              <p class="label">Dietary preference</p>
              <Segmented
                ariaLabel="Dietary preference"
                value={profile.dietaryPreference ?? 'non_veg'}
                onChange={(v) => updateProfile({ dietaryPreference: v })}
                options={[
                  { value: 'non_veg', label: 'Non-veg' },
                  { value: 'eggetarian', label: 'Egg' },
                  { value: 'veg', label: 'Veg' },
                  { value: 'vegan', label: 'Vegan' }
                ]}
              />
            </div>

            <div class="pt-1 border-t border-[var(--border)]">
              <Switch
                checked={plan.carbCycling ?? true}
                onChange={(checked) => updateWithRecalc({ carbCycling: checked })}
                label="Workout vs rest day carb cycling (rest day −12%)"
              />
            </div>
          </div>
        )}
      </Card>

      {/* Program */}
      <Card class="overflow-hidden">
        <button
          onClick={() => setProgramOpen((v) => !v)}
          aria-expanded={programOpen}
          class="w-full flex items-center justify-between gap-3 px-5 py-4 text-left"
        >
          <span class="min-w-0">
            <span class="t-headline block">Program</span>
            <span class="t-caption block mt-0.5">
              {plan.style === 'coached' ? 'Coached' : 'Manual'} · {plan.diet} · {plan.proteinLevel} protein
            </span>
          </span>
          <IconChevronDown
            size={16}
            class={`shrink-0 text-[var(--text-muted)] transition-transform duration-200 ${programOpen ? 'rotate-180' : ''}`}
          />
        </button>

        {programOpen && (
          <div class="px-5 pb-5 pt-1 space-y-4 border-t border-[var(--border)]">
            <div>
              <p class="label">Style</p>
              <Segmented
                ariaLabel="Program style"
                value={plan.style}
                onChange={(s) => updateWithRecalc({ style: s })}
                options={[
                  { value: 'coached', label: 'Coached' },
                  { value: 'manual', label: 'Manual' }
                ]}
              />
            </div>

            {plan.style === 'manual' && (
              <div>
                <label class="label" for="plan-manual-cal">
                  Manual daily calories
                </label>
                <input
                  id="plan-manual-cal"
                  type="number"
                  inputMode="numeric"
                  value={manualCalInput}
                  onInput={(e) => {
                    const raw = (e.target as HTMLInputElement).value;
                    setManualCalInput(raw);
                    const n = Number(raw);
                    if (raw !== '' && !Number.isNaN(n) && n >= 800 && n <= 8000) {
                      updateWithRecalc({ manualCalories: Math.round(n) });
                    }
                  }}
                  onBlur={() => {
                    const n = Number(manualCalInput);
                    const fallback = plan.manualCalories ?? plan.targetCalories;
                    const clamped =
                      manualCalInput === '' || Number.isNaN(n)
                        ? fallback
                        : Math.max(800, Math.min(8000, Math.round(n)));
                    setManualCalInput(String(clamped));
                    if (clamped !== fallback) updateWithRecalc({ manualCalories: clamped });
                  }}
                  class="field"
                />
              </div>
            )}

            <div>
              <p class="label">Diet</p>
              <Segmented
                ariaLabel="Diet"
                value={plan.diet}
                onChange={(d) => updateWithRecalc({ diet: d })}
                options={[
                  { value: 'balanced', label: 'Balanced' },
                  { value: 'low-fat', label: 'Low-fat' },
                  { value: 'low-carb', label: 'Low-carb' },
                  { value: 'keto', label: 'Keto' }
                ]}
              />
            </div>

            <div>
              <p class="label">Protein level</p>
              <Segmented
                ariaLabel="Protein level"
                value={plan.proteinLevel}
                onChange={(p) => updateWithRecalc({ proteinLevel: p })}
                options={[
                  { value: 'low', label: 'Low' },
                  { value: 'moderate', label: 'Moderate' },
                  { value: 'high', label: 'High' },
                  { value: 'extra-high', label: 'Extra' }
                ]}
              />
            </div>

            <div>
              <p class="label">Calorie floor</p>
              <Segmented
                ariaLabel="Calorie floor"
                value={plan.calorieFloor}
                onChange={(f) => updateWithRecalc({ calorieFloor: f })}
                options={[
                  { value: 1200, label: '1200 kcal' },
                  { value: 800, label: '800 kcal' },
                  { value: 0, label: 'None' }
                ]}
              />
            </div>
          </div>
        )}
      </Card>
    </div>
  );
}
