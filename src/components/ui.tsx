import type { ComponentChildren, JSX } from 'preact';

/** Shared presentation primitives. Layout and styling only: no app state. */

type CardProps = {
  children?: ComponentChildren;
  class?: string;
  hero?: boolean;
  as?: 'div' | 'section' | 'article' | 'button';
} & Record<string, unknown>;

export function Card({ children, class: className = '', hero = false, as, ...rest }: CardProps) {
  const Tag = (as ?? 'div') as 'div';
  return (
    <Tag class={`${hero ? 'card-hero' : 'card'} ${className}`} {...rest}>
      {children}
    </Tag>
  );
}

export function SectionHeader({
  title,
  hint,
  action
}: {
  title: string;
  hint?: string;
  action?: ComponentChildren;
}) {
  return (
    <div class="flex items-end justify-between gap-3 mb-2.5">
      <div class="min-w-0">
        <h2 class="t-headline">{title}</h2>
        {hint && <p class="t-sub mt-0.5">{hint}</p>}
      </div>
      {action && <div class="shrink-0">{action}</div>}
    </div>
  );
}

export function Meter({
  value,
  max,
  color,
  height = 6,
  label
}: {
  value: number;
  max: number;
  color: string;
  height?: number;
  label?: string;
}) {
  const pct = max > 0 ? Math.min(100, Math.max(0, (value / max) * 100)) : 0;
  return (
    <div
      class="meter"
      style={{ height: `${height}px` }}
      role="progressbar"
      aria-valuenow={Math.round(value)}
      aria-valuemin={0}
      aria-valuemax={Math.round(max)}
      aria-label={label}
    >
      <span style={{ width: `${pct}%`, background: color }} />
    </div>
  );
}

export function EmptyState({
  title,
  body,
  action,
  icon
}: {
  title: string;
  body: string;
  action?: ComponentChildren;
  icon?: ComponentChildren;
}) {
  return (
    <div class="empty">
      {icon && <div class="text-[var(--text-muted)] mb-0.5">{icon}</div>}
      <p class="empty-title">{title}</p>
      <p class="empty-body">{body}</p>
      {action && <div class="pt-1.5">{action}</div>}
    </div>
  );
}

export function Segmented<T extends string | number>({
  options,
  value,
  onChange,
  ariaLabel,
  class: className = ''
}: {
  options: Array<{ value: T; label: string }>;
  value: T;
  onChange: (next: T) => void;
  ariaLabel: string;
  class?: string;
}) {
  return (
    <div class={`seg ${className}`} role="group" aria-label={ariaLabel}>
      {options.map((o) => (
        <button
          key={String(o.value)}
          type="button"
          aria-pressed={o.value === value}
          onClick={() => onChange(o.value)}
        >
          {o.label}
        </button>
      ))}
    </div>
  );
}

export function Skeleton({ class: className = '' }: { class?: string }) {
  return <div class={`skeleton ${className}`} />;
}

export function LoadingScreen() {
  return (
    <div class="min-h-screen bg-[var(--bg)] px-4 pt-16" aria-busy="true" aria-label="Loading CALTRACKER">
      <div class="max-w-md mx-auto space-y-4">
        <Skeleton class="h-7 w-32" />
        <div class="card p-5 space-y-3">
          <Skeleton class="h-3 w-24" />
          <Skeleton class="h-10 w-40" />
          <Skeleton class="h-2 w-full" />
          <div class="grid grid-cols-3 gap-3 pt-2">
            <Skeleton class="h-8" />
            <Skeleton class="h-8" />
            <Skeleton class="h-8" />
          </div>
        </div>
        <div class="card p-4">
          <Skeleton class="h-24 w-full" />
        </div>
      </div>
    </div>
  );
}

/** Display-only rounding: imported foods can carry long decimals (257.887). */
export function fmt(value: number, digits = 0): string {
  if (!Number.isFinite(value)) return '—';
  const rounded = Number(value.toFixed(digits));
  return rounded.toLocaleString('en-IN', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits
  });
}
