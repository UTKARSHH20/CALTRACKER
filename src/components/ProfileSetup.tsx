import { useState } from 'preact/hooks';
import type { ActivityLevel, GoalType, PlanConfig, Sex, UserProfile } from '../types';
import { computeBaselineExpenditure, computeMacroTargets } from '../engine/analytics';
import { Segmented } from './ui';

interface Props {
  plan: PlanConfig;
  initialWeightKg?: number;
  isModal?: boolean;
  onSave: (profile: UserProfile, weightKg: number, goalType: GoalType, nextPlan: PlanConfig) => void;
  onCancel?: () => void;
}

const ACTIVITY_OPTIONS: Array<{ id: ActivityLevel; label: string; hint: string }> = [
  { id: 'sedentary', label: 'Sedentary', hint: 'Desk job, little exercise' },
  { id: 'light', label: 'Light', hint: '1–3 workouts a week' },
  { id: 'moderate', label: 'Moderate', hint: '3–5 workouts a week' },
  { id: 'active', label: 'Active', hint: '6–7 workouts a week' },
  { id: 'athlete', label: 'Athlete', hint: 'Heavy daily training' }
];

const GOAL_OPTIONS: Array<{ id: GoalType; label: string; hint: string }> = [
  { id: 'lose', label: 'Lose', hint: 'Gentle deficit, −0.35 kg/wk' },
  { id: 'maintain', label: 'Maintain', hint: 'Hold current weight' },
  { id: 'gain', label: 'Gain', hint: 'Lean surplus, +0.25 kg/wk' }
];

export function ProfileSetup({ plan, initialWeightKg, isModal, onSave, onCancel }: Props) {
  const [sex, setSex] = useState<Sex | ''>(isModal ? (plan.profile?.sex ?? '') : '');
  const [age, setAge] = useState(isModal && plan.profile?.age ? String(plan.profile.age) : '');
  const [heightCm, setHeightCm] = useState(
    isModal && plan.profile?.heightCm ? String(plan.profile.heightCm) : ''
  );
  const [weightKg, setWeightKg] = useState(isModal && initialWeightKg ? String(initialWeightKg) : '');
  const [activityLevel, setActivityLevel] = useState<ActivityLevel | ''>(
    isModal ? (plan.profile?.activityLevel ?? '') : ''
  );
  const [goalType, setGoalType] = useState<GoalType | ''>(isModal ? plan.goalType : '');

  const ageNum = Number(age);
  const heightNum = Number(heightCm);
  const weightNum = Number(weightKg);

  const ageValid = age.trim() !== '' && Number.isFinite(ageNum) && ageNum >= 13 && ageNum <= 100;
  const heightValid =
    heightCm.trim() !== '' && Number.isFinite(heightNum) && heightNum >= 100 && heightNum <= 250;
  const weightValid =
    weightKg.trim() !== '' && Number.isFinite(weightNum) && weightNum >= 25 && weightNum <= 300;
  const canSubmit =
    sex !== '' && activityLevel !== '' && goalType !== '' && ageValid && heightValid && weightValid;

  const buildPlan = (): { profile: UserProfile; weight: number; nextPlan: PlanConfig } | null => {
    if (!canSubmit) return null;
    const profile: UserProfile = {
      sex: sex as Sex,
      age: Math.round(ageNum),
      heightCm: Math.round(heightNum),
      activityLevel: activityLevel as ActivityLevel,
      trainingExperience: plan.profile?.trainingExperience ?? 'beginner',
      workoutType: plan.profile?.workoutType ?? 'mixed',
      dietaryPreference: plan.profile?.dietaryPreference
    };
    const rateKgPerWeek = goalType === 'lose' ? -0.35 : goalType === 'gain' ? 0.25 : 0;
    const wRounded = Math.round(weightNum * 10) / 10;
    const exp = computeBaselineExpenditure(profile, wRounded);
    const basePlan: PlanConfig = {
      ...plan,
      goalType: goalType as GoalType,
      rateKgPerWeek,
      profile,
      estimatedExpenditure: exp
    };
    const targets = computeMacroTargets(exp, basePlan, wRounded, false);
    return { profile, weight: wRounded, nextPlan: { ...basePlan, ...targets } };
  };

  const preview = buildPlan();

  const handleSubmit = (e: Event) => {
    e.preventDefault();
    const built = buildPlan();
    if (!built) return;
    onSave(built.profile, built.weight, goalType as GoalType, built.nextPlan);
  };

  const formCard = (
    <form
      onSubmit={handleSubmit}
      class={`w-full max-w-md ${isModal ? 'bg-[var(--surface)] border border-[var(--border)] rounded-[var(--radius-card)]' : ''} p-5 sm:p-6 space-y-5`}
    >
      <div>
        {!isModal && (
          <div class="flex items-center gap-2 mb-5">
            <img src="/icon.svg" alt="" class="w-7 h-7 rounded-lg" />
            <span class="text-[15px] font-semibold tracking-[-0.01em]">CALTRACKER</span>
          </div>
        )}
        <p class="eyebrow">{isModal ? 'Profile' : 'Setup · 1 of 1'}</p>
        <h1 class="t-title mt-1.5">
          {isModal ? 'Edit your profile' : 'Let’s set your targets'}
        </h1>
        <p class="t-sub mt-1.5">
          {isModal
            ? 'Changing these recalculates your calorie and macro targets.'
            : 'Six answers are enough to work out a daily calorie and protein target that fits you. Everything stays on this device.'}
        </p>
      </div>

      <div class="space-y-2">
        <p class="label">Sex</p>
        <Segmented
          ariaLabel="Sex"
          value={sex}
          onChange={(v) => setSex(v)}
          options={[
            { value: 'male', label: 'Male' },
            { value: 'female', label: 'Female' }
          ]}
        />
      </div>

      <div class="grid grid-cols-3 gap-2.5">
        <div>
          <label class="label" for="setup-age">
            Age
          </label>
          <input
            id="setup-age"
            type="number"
            inputMode="numeric"
            min="13"
            max="100"
            placeholder="20"
            value={age}
            onInput={(e) => setAge((e.target as HTMLInputElement).value)}
            class="field"
            aria-invalid={age.trim() !== '' && !ageValid}
          />
        </div>
        <div>
          <label class="label" for="setup-height">
            Height cm
          </label>
          <input
            id="setup-height"
            type="number"
            inputMode="numeric"
            min="100"
            max="250"
            placeholder="175"
            value={heightCm}
            onInput={(e) => setHeightCm((e.target as HTMLInputElement).value)}
            class="field"
            aria-invalid={heightCm.trim() !== '' && !heightValid}
          />
        </div>
        <div>
          <label class="label" for="setup-weight">
            Weight kg
          </label>
          <input
            id="setup-weight"
            type="number"
            inputMode="decimal"
            step="0.1"
            min="25"
            max="300"
            placeholder="72.5"
            value={weightKg}
            onInput={(e) => setWeightKg((e.target as HTMLInputElement).value)}
            class="field"
            aria-invalid={weightKg.trim() !== '' && !weightValid}
          />
        </div>
      </div>

      <div class="space-y-2">
        <p class="label">Activity level</p>
        <div class="space-y-1.5">
          {ACTIVITY_OPTIONS.map((opt) => {
            const active = activityLevel === opt.id;
            return (
              <button
                key={opt.id}
                type="button"
                onClick={() => setActivityLevel(opt.id)}
                aria-pressed={active}
                class={`w-full min-h-[52px] px-3.5 rounded-[var(--radius-control)] text-left border flex items-center justify-between gap-3 transition-colors duration-150 ${
                  active
                    ? 'bg-[var(--accent-soft)] border-[var(--accent-line)]'
                    : 'bg-[var(--surface-sunken)] border-[var(--border)] hover:border-[var(--border-strong)]'
                }`}
              >
                <span class={`t-body font-medium ${active ? 'text-[var(--accent)]' : ''}`}>
                  {opt.label}
                </span>
                <span class="t-caption text-[var(--text-muted)] text-right">{opt.hint}</span>
              </button>
            );
          })}
        </div>
      </div>

      <div class="space-y-2">
        <p class="label">Goal</p>
        <div class="grid grid-cols-3 gap-2">
          {GOAL_OPTIONS.map((opt) => {
            const active = goalType === opt.id;
            return (
              <button
                key={opt.id}
                type="button"
                onClick={() => setGoalType(opt.id)}
                aria-pressed={active}
                class={`min-h-[64px] px-2 py-2 rounded-[var(--radius-control)] border text-center transition-colors duration-150 ${
                  active
                    ? 'bg-[var(--accent-soft)] border-[var(--accent-line)]'
                    : 'bg-[var(--surface-sunken)] border-[var(--border)] hover:border-[var(--border-strong)]'
                }`}
              >
                <span class={`t-body font-semibold block ${active ? 'text-[var(--accent)]' : ''}`}>
                  {opt.label}
                </span>
                <span class="text-[11px] text-[var(--text-muted)] block mt-0.5 leading-tight">
                  {opt.hint}
                </span>
              </button>
            );
          })}
        </div>
      </div>

      {preview ? (
        <div class="card-flat p-3.5">
          <p class="eyebrow">Your starting targets</p>
          <p class="t-headline mt-1 tabular-nums">
            {preview.nextPlan.targetCalories} kcal · {preview.nextPlan.targetProtein} g protein
          </p>
          <p class="t-caption mt-0.5 tabular-nums">
            {preview.nextPlan.targetFat} g fat · {preview.nextPlan.targetCarbs} g carbs · burn estimate{' '}
            {preview.nextPlan.estimatedExpenditure} kcal
          </p>
        </div>
      ) : (
        <p class="t-caption text-[var(--text-muted)]">
          Fill in every field to see your starting targets.
        </p>
      )}

      <div class="flex gap-2 pt-1">
        {isModal && onCancel && (
          <button type="button" onClick={onCancel} class="btn btn-secondary">
            Cancel
          </button>
        )}
        <button type="submit" disabled={!canSubmit} class="btn btn-primary flex-1">
          {isModal ? 'Save profile' : 'Start tracking'}
        </button>
      </div>

      {!isModal && (
        <p class="t-caption text-[var(--text-muted)] text-center">
          Offline by default · no account · no tracking
        </p>
      )}
    </form>
  );

  if (isModal) {
    return (
      <div class="fixed inset-0 z-50 bg-[var(--scrim)] backdrop-blur-[2px] flex items-start sm:items-center justify-center p-4 overflow-y-auto animate-fade">
        {formCard}
      </div>
    );
  }

  return (
    <div class="min-h-screen bg-[var(--bg)] text-[var(--text-primary)] flex items-start sm:items-center justify-center p-4 py-8">
      {formCard}
    </div>
  );
}
