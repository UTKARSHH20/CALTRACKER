import { useState } from 'preact/hooks';
import type { ActivityLevel, GoalType, PlanConfig, Sex, UserProfile } from '../types';
import { computeBaselineExpenditure, computeMacroTargets } from '../engine/analytics';

interface Props {
  plan: PlanConfig;
  initialWeightKg?: number;
  isModal?: boolean;
  onSave: (profile: UserProfile, weightKg: number, goalType: GoalType, nextPlan: PlanConfig) => void;
  onCancel?: () => void;
}

const ACTIVITY_OPTIONS: Array<{ id: ActivityLevel; label: string; hint: string }> = [
  { id: 'sedentary', label: 'Sedentary', hint: 'Desk job, little exercise' },
  { id: 'light', label: 'Light', hint: '1–3 workouts / week' },
  { id: 'moderate', label: 'Moderate', hint: '3–5 workouts / week' },
  { id: 'active', label: 'Active', hint: '6–7 workouts / week' },
  { id: 'athlete', label: 'Athlete', hint: 'Heavy daily training' }
];

const GOAL_OPTIONS: Array<{ id: GoalType; label: string; hint: string }> = [
  { id: 'lose', label: 'Lose', hint: 'Gentle deficit (-0.35 kg/wk)' },
  { id: 'maintain', label: 'Maintain', hint: 'Hold current weight' },
  { id: 'gain', label: 'Gain', hint: 'Lean surplus (+0.25 kg/wk)' }
];

export function ProfileSetup({ plan, initialWeightKg, isModal, onSave, onCancel }: Props) {
  const [sex, setSex] = useState<Sex | ''>(isModal ? (plan.profile?.sex ?? '') : '');
  const [age, setAge] = useState(isModal && plan.profile?.age ? String(plan.profile.age) : '');
  const [heightCm, setHeightCm] = useState(
    isModal && plan.profile?.heightCm ? String(plan.profile.heightCm) : ''
  );
  const [weightKg, setWeightKg] = useState(
    isModal && initialWeightKg ? String(initialWeightKg) : ''
  );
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
  const canSubmit = sex !== '' && activityLevel !== '' && goalType !== '' && ageValid && heightValid && weightValid;

  const handleSubmit = (e: Event) => {
    e.preventDefault();
    if (!canSubmit) return;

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
    const nextPlan: PlanConfig = { ...basePlan, ...targets };
    onSave(profile, wRounded, goalType as GoalType, nextPlan);
  };

  const formCard = (
    <form
      onSubmit={handleSubmit}
      class="w-full max-w-md bg-[var(--surface)] border border-[var(--border)] rounded-2xl p-5 space-y-4"
    >
      <div>
        <h1 class="text-xl font-semibold tracking-tight text-[var(--text-primary)]">
          {isModal ? 'Edit profile' : 'Welcome to CALTRACKER'}
        </h1>
        <p class="text-xs text-[var(--text-secondary)] mt-1">
          Tell us a bit about you so we can calculate your daily calorie and macro targets.
        </p>
      </div>

      <div class="space-y-1.5">
        <div class="text-xs text-[var(--text-secondary)]">Sex</div>
        <div class="grid grid-cols-2 gap-2">
          {(['male', 'female'] as const).map((s) => (
            <button
              key={s}
              type="button"
              onClick={() => setSex(s)}
              class={`min-h-[42px] rounded-[10px] text-xs font-medium capitalize border transition-colors ${
                sex === s
                  ? 'bg-[var(--accent)] text-[var(--accent-ink)] border-[var(--accent)]'
                  : 'bg-[var(--bg)] text-[var(--text-secondary)] border-[var(--border)]'
              }`}
            >
              {s}
            </button>
          ))}
        </div>
      </div>

      <div class="grid grid-cols-3 gap-2">
        <div>
          <label class="text-xs text-[var(--text-secondary)] block mb-1">Age (yrs)</label>
          <input
            type="number"
            inputMode="numeric"
            min="13"
            max="100"
            placeholder="13–100"
            value={age}
            onInput={(e) => setAge((e.target as HTMLInputElement).value)}
            class="w-full h-11 bg-[var(--bg)] border border-[var(--border)] rounded-[10px] px-2.5 text-sm tabular-nums"
          />
        </div>
        <div>
          <label class="text-xs text-[var(--text-secondary)] block mb-1">Height (cm)</label>
          <input
            type="number"
            inputMode="numeric"
            min="100"
            max="250"
            placeholder="100–250"
            value={heightCm}
            onInput={(e) => setHeightCm((e.target as HTMLInputElement).value)}
            class="w-full h-11 bg-[var(--bg)] border border-[var(--border)] rounded-[10px] px-2.5 text-sm tabular-nums"
          />
        </div>
        <div>
          <label class="text-xs text-[var(--text-secondary)] block mb-1">Weight (kg)</label>
          <input
            type="number"
            inputMode="decimal"
            step="0.1"
            min="25"
            max="300"
            placeholder="25–300"
            value={weightKg}
            onInput={(e) => setWeightKg((e.target as HTMLInputElement).value)}
            class="w-full h-11 bg-[var(--bg)] border border-[var(--border)] rounded-[10px] px-2.5 text-sm tabular-nums"
          />
        </div>
      </div>

      <div class="space-y-1.5">
        <div class="text-xs text-[var(--text-secondary)]">Activity level</div>
        <div class="space-y-1.5">
          {ACTIVITY_OPTIONS.map((opt) => (
            <button
              key={opt.id}
              type="button"
              onClick={() => setActivityLevel(opt.id)}
              class={`w-full min-h-[42px] px-3 rounded-[10px] text-left border flex items-center justify-between transition-colors ${
                activityLevel === opt.id
                  ? 'bg-[var(--accent)]/15 text-[var(--accent)] border-[var(--accent)]'
                  : 'bg-[var(--bg)] text-[var(--text-primary)] border-[var(--border)]'
              }`}
            >
              <span class="text-xs font-medium">{opt.label}</span>
              <span class="text-[11px] text-[var(--text-muted)]">{opt.hint}</span>
            </button>
          ))}
        </div>
      </div>

      <div class="space-y-1.5">
        <div class="text-xs text-[var(--text-secondary)]">Goal</div>
        <div class="grid grid-cols-3 gap-2">
          {GOAL_OPTIONS.map((opt) => (
            <button
              key={opt.id}
              type="button"
              onClick={() => setGoalType(opt.id)}
              class={`min-h-[42px] rounded-[10px] text-xs font-medium border transition-colors ${
                goalType === opt.id
                  ? 'bg-[var(--accent)] text-[var(--accent-ink)] border-[var(--accent)]'
                  : 'bg-[var(--bg)] text-[var(--text-secondary)] border-[var(--border)]'
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </div>

      <div class="flex gap-2 pt-1">
        {isModal && onCancel && (
          <button
            type="button"
            onClick={onCancel}
            class="h-11 px-4 rounded-[10px] bg-[var(--bg)] border border-[var(--border)] text-xs font-medium text-[var(--text-secondary)]"
          >
            Cancel
          </button>
        )}
        <button
          type="submit"
          disabled={!canSubmit}
          class={`flex-1 h-11 rounded-[10px] bg-[var(--accent)] text-[var(--accent-ink)] text-sm font-medium transition-opacity ${
            canSubmit ? 'hover:opacity-90' : 'opacity-45 cursor-not-allowed'
          }`}
        >
          {isModal ? 'Save profile' : 'Continue'}
        </button>
      </div>
    </form>
  );

  if (isModal) {
    return (
      <div class="fixed inset-0 z-50 bg-black/75 flex items-center justify-center p-4 overflow-y-auto">
        {formCard}
      </div>
    );
  }

  return (
    <div class="min-h-screen bg-[var(--bg)] text-[var(--text-primary)] flex items-center justify-center p-4">
      {formCard}
    </div>
  );
}
