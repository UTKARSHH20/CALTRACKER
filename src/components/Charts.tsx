import { useEffect, useState } from 'preact/hooks';
import type { TrendPoint } from '../engine/analytics';

export function CalorieRing({
  eaten,
  target,
  size = 84
}: {
  eaten: number;
  target: number;
  size?: number;
}) {
  const stroke = 7;
  const r = (size - stroke) / 2;
  const circ = 2 * Math.PI * r;
  const pct = target > 0 ? Math.min(1, Math.max(0, eaten / target)) : 0;
  const offset = circ * (1 - pct);
  const over = target > 0 && eaten > target * 1.05;

  return (
    <div class="relative shrink-0 flex items-center justify-center" style={{ width: size, height: size }}>
      <svg width={size} height={size} class="-rotate-90">
        <circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          stroke="var(--border-strong)"
          stroke-width={stroke}
        />
        {eaten === 0 && (
          <circle cx={size - stroke / 2} cy={size / 2} r={stroke / 2} fill="var(--accent)" />
        )}
        <circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          stroke={over ? 'var(--warning)' : 'var(--accent)'}
          stroke-width={stroke}
          stroke-dasharray={circ}
          stroke-dashoffset={offset}
          stroke-linecap="round"
          class="transition-[stroke-dashoffset] duration-500 ease-out"
        />
      </svg>
      <span class="absolute text-xs font-semibold tabular-nums text-[var(--text-primary)]">
        {Math.round(pct * 100)}%
      </span>
    </div>
  );
}

export function WeekBarChart({
  days,
  target
}: {
  days: Array<{ label: string; kcal: number; isToday?: boolean }>;
  target: number;
}) {
  const [activeIdx, setActiveIdx] = useState<number | null>(null);
  const maxVal = Math.max(target * 1.06, ...days.map((d) => d.kcal), 100);
  const targetPct = Math.min(94, (target / maxVal) * 100);

  const summary = `${days.map((d) => `${d.label} ${d.kcal} kcal`).join(', ')}. Target ${target} kcal.`;

  return (
    <div class="w-full pt-3" role="group" aria-label={`Weekly calorie chart. ${summary}`}>
      <div class="relative h-32 pl-[46px] flex items-end justify-between gap-1.5 sm:gap-3">
        {/* Target reference line */}
        <div
          class="absolute left-0 right-0 border-t border-dashed border-[var(--text-muted)]/50 pointer-events-none"
          style={{ bottom: `${targetPct}%` }}
        >
          <span class="absolute left-0 -top-2 pr-1.5 bg-[var(--surface)] text-[11px] font-medium text-[var(--text-muted)] tabular-nums leading-none">
            {target.toLocaleString('en-IN')}
          </span>
        </div>

        {days.map((d, idx) => {
          const h = Math.max(5, Math.min(100, (d.kcal / maxVal) * 100));
          const isSelected = activeIdx === idx;
          return (
            <button
              key={d.label}
              type="button"
              onClick={() => setActiveIdx(isSelected ? null : idx)}
              onMouseEnter={() => setActiveIdx(idx)}
              onMouseLeave={() => setActiveIdx(null)}
              onFocus={() => setActiveIdx(idx)}
              onBlur={() => setActiveIdx(null)}
              class="flex-1 min-w-0 flex flex-col items-center h-full justify-end relative z-10 group rounded-md"
              aria-label={`${d.label}: ${d.kcal} kcal`}
            >
              {isSelected && d.kcal > 0 && (
                <span class="absolute -top-6 px-2 py-0.5 rounded-md bg-[var(--surface-raised)] border border-[var(--border-strong)] text-[11px] font-medium tabular-nums text-[var(--text-primary)] whitespace-nowrap shadow-[var(--shadow-1)]">
                  {d.kcal.toLocaleString('en-IN')}
                </span>
              )}
              <div
                class={`w-[18px] sm:w-[26px] rounded-full transition-all duration-300 ${
                  d.kcal === 0
                    ? 'bg-[var(--border-strong)]'
                    : d.isToday
                      ? 'bg-[var(--accent)] shadow-[0_0_12px_rgba(217,139,58,0.3)]'
                      : 'bg-[var(--text-muted)] group-hover:bg-[var(--text-secondary)]'
                }`}
                style={{ height: `${d.kcal === 0 ? 5 : h}%` }}
              />
            </button>
          );
        })}
      </div>
      <div class="flex justify-between gap-1.5 sm:gap-3 pl-[46px] mt-2.5">
        {days.map((d) => (
          <span
            key={d.label}
            class={`flex-1 min-w-0 text-center text-[12px] truncate ${
              d.isToday ? 'text-[var(--text-primary)] font-medium' : 'text-[var(--text-muted)]'
            }`}
          >
            {d.label}
          </span>
        ))}
      </div>
    </div>
  );
}

export function WeightTrendChart({
  points,
  height = 160
}: {
  points: TrendPoint[];
  height?: number;
}) {
  if (points.length === 0) {
    return (
      <div class="h-32 flex items-center justify-center text-xs text-[var(--text-secondary)]">
        Log your weight in More to see trend
      </div>
    );
  }

  const w = 320;
  const padX = 32;
  const padY = 14;
  const bottomPad = 24;
  const vals = points.flatMap((p) => (p.scaleKg !== null ? [p.scaleKg, p.trendKg] : [p.trendKg]));
  const minV = Math.min(...vals) - 0.5;
  const maxV = Math.max(...vals) + 0.5;
  const span = Math.max(1, maxV - minV);

  const toX = (i: number) =>
    points.length === 1 ? (w + padX) / 2 : padX + (i / (points.length - 1)) * (w - padX - 8);
  const toY = (v: number) => height - bottomPad - ((v - minV) / span) * (height - padY - bottomPad);

  const linePath = points
    .map((p, i) => `${i === 0 ? 'M' : 'L'} ${toX(i).toFixed(1)} ${toY(p.trendKg).toFixed(1)}`)
    .join(' ');

  const startLabel = points[0].date.slice(5);
  const endLabel = points[points.length - 1].date.slice(5);

  return (
    <svg
      viewBox={`0 0 ${w} ${height}`}
      class="w-full"
      style={{ height: `${height}px` }}
      role="img"
      aria-label={`Weight trend from ${points[0].date} (${points[0].trendKg.toFixed(1)} kg) to ${points[points.length - 1].date} (${points[points.length - 1].trendKg.toFixed(1)} kg)`}
    >
      {[padY, (height - bottomPad + padY) / 2, height - bottomPad].map((y, idx) => (
        <line
          key={idx}
          x1={padX}
          y1={y}
          x2={w - 8}
          y2={y}
          stroke="var(--border)"
          stroke-dasharray="3 3"
        />
      ))}
      <text x={0} y={padY + 4} fill="var(--text-muted)" font-size="10" font-family="monospace">
        {maxV.toFixed(1)}
      </text>
      <text x={0} y={height - bottomPad + 4} fill="var(--text-muted)" font-size="10" font-family="monospace">
        {minV.toFixed(1)}
      </text>
      <path d={linePath} fill="none" stroke="var(--accent)" stroke-width="2" stroke-linecap="round" />
      {points.map((p, i) =>
        p.scaleKg !== null ? (
          <circle key={p.date} cx={toX(i)} cy={toY(p.scaleKg)} r="2.5" fill="var(--text-secondary)" opacity="0.7" />
        ) : null
      )}
      <text x={padX} y={height - 4} fill="var(--text-muted)" font-size="10" font-family="monospace">
        {startLabel}
      </text>
      {points.length > 1 && (
        <text
          x={w - 8}
          y={height - 4}
          text-anchor="end"
          fill="var(--text-muted)"
          font-size="10"
          font-family="monospace"
        >
          {endLabel}
        </text>
      )}
    </svg>
  );
}

/* ----------------------------------------------------------------------------
   Gauge dial and week strip for the Gauge Premium dashboard.
   The dial is one 240 degree arc for the day, with the three macros as rings
   nested inside it, so the whole day reads in one place.
   -------------------------------------------------------------------------- */

const SWEEP = (240 / 360) * Math.PI * 2;

function arcLen(r: number) {
  return 2 * Math.PI * r * (240 / 360);
}

function useReducedMotion() {
  const [reduced, setReduced] = useState(false);
  useEffect(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return;
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    setReduced(mq.matches);
    const onChange = () => setReduced(mq.matches);
    mq.addEventListener?.('change', onChange);
    return () => mq.removeEventListener?.('change', onChange);
  }, []);
  return reduced;
}

/** Counts a number up once on mount, unless motion is reduced. */
function useCountUp(value: number, resetKey?: number) {
  const reduced = useReducedMotion();
  const [shown, setShown] = useState(reduced ? value : 0);
  useEffect(() => {
    if (reduced) {
      setShown(value);
      return;
    }
    let frame = 0;
    const start = performance.now();
    const tick = (now: number) => {
      const p = Math.min(1, (now - start) / 400);
      setShown(Math.round(value * (1 - Math.pow(1 - p, 3))));
      if (p < 1) frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [value, reduced, resetKey]);
  return shown;
}

export function GaugeDial({
  eaten,
  target,
  remaining,
  protein,
  fat,
  carbs,
  resetKey
}: {
  eaten: number;
  target: number;
  remaining: number;
  protein: { value: number; target: number };
  fat: { value: number; target: number };
  carbs: { value: number; target: number };
  resetKey?: number;
}) {
  const shown = useCountUp(Math.abs(remaining), resetKey);
  const over = remaining < 0;
  const pct = (v: number, t: number) => (t > 0 ? Math.min(1, Math.max(0, v / t)) : 0);

  const mainLen = arcLen(92);
  const rings = [
    { r: 76, len: arcLen(76), value: protein.value, max: protein.target, color: 'var(--dash-m-protein)' },
    { r: 65, len: arcLen(65), value: fat.value, max: fat.target, color: 'var(--dash-m-fat)' },
    { r: 54, len: arcLen(54), value: carbs.value, max: carbs.target, color: 'var(--dash-m-carbs)' }
  ];

  return (
    <div class="relative mx-auto w-[300px] max-w-full" style={{ aspectRatio: '300 / 196' }}>
      <svg
        viewBox="0 0 300 196"
        class="absolute inset-0 h-full w-full"
        role="img"
        aria-label={`${Math.abs(remaining)} kcal ${over ? 'over' : 'left'} of ${target}. Protein ${Math.round(protein.value)} of ${protein.target} grams, fat ${Math.round(fat.value)} of ${fat.target}, carbs ${Math.round(carbs.value)} of ${carbs.target}.`}
      >
        <g transform="rotate(150 150 110)" fill="none">
          <circle cx="150" cy="110" r="92" stroke="var(--dash-edge-soft)" stroke-width="12" stroke-dasharray={`${mainLen} 999`} />
          <circle
            class="dash-draw"
            style={{ '--len': mainLen } as Record<string, string | number>}
            cx="150"
            cy="110"
            r="92"
            stroke={over ? 'var(--warning)' : 'var(--accent)'}
            stroke-width="12"
            stroke-linecap="round"
            stroke-dasharray={`${mainLen * pct(eaten, target)} 999`}
          />
          {rings.map((ring) => (
            <g key={ring.r}>
              <circle cx="150" cy="110" r={ring.r} stroke="var(--dash-edge-soft)" stroke-width="5" stroke-dasharray={`${ring.len} 999`} />
              <circle
                class="dash-draw"
                style={{ '--len': ring.len } as Record<string, string | number>}
                cx="150"
                cy="110"
                r={ring.r}
                stroke={ring.color}
                stroke-width="5"
                stroke-dasharray={`${ring.len * pct(ring.value, ring.max)} 999`}
              />
            </g>
          ))}
        </g>
        <text x="60" y="170" text-anchor="middle" fill="var(--text-muted)" font-size="9" font-family="ui-monospace, SFMono-Regular, Menlo, monospace">
          0
        </text>
        <text x="240" y="170" text-anchor="middle" fill="var(--text-muted)" font-size="9" font-family="ui-monospace, SFMono-Regular, Menlo, monospace">
          {target.toLocaleString('en-IN')}
        </text>
      </svg>

      <div class="absolute inset-x-0 top-[37%] text-center">
        <div class="dash-num text-[54px] leading-[0.92] tracking-[-0.05em]">{shown.toLocaleString('en-IN')}</div>
        <div class="mt-1 text-[12px] text-[var(--text-secondary)]">{over ? 'kcal over' : 'kcal left'}</div>
        <div class="mt-1.5 font-mono text-[9.5px] tracking-[0.06em] text-[var(--text-muted)]">
          {eaten.toLocaleString('en-IN')} / {target.toLocaleString('en-IN')} eaten
        </div>
      </div>
    </div>
  );
}

export function WeekStrip({
  days,
  target
}: {
  days: Array<{ label: string; kcal: number; isToday?: boolean }>;
  target: number;
}) {
  const [selected, setSelected] = useState<number | null>(null);
  const maxVal = Math.max(target * 1.06, ...days.map((d) => d.kcal), 100);
  const targetPct = Math.min(94, (target / maxVal) * 100);
  const summary = `${days.map((d) => `${d.label} ${d.kcal} kcal`).join(', ')}. Target ${target} kcal.`;

  return (
    <div role="group" aria-label={`Weekly calorie chart. ${summary}`}>
      <div class="relative mt-3 grid h-[88px] grid-cols-7 items-end gap-2">
        <div
          class="pointer-events-none absolute inset-x-0 border-t border-dashed border-[var(--dash-edge)]"
          style={{ bottom: `${targetPct}%` }}
        >
          <span class="absolute right-0 -top-[11px] font-mono text-[8.5px] tabular-nums text-[var(--text-muted)]">
            {target.toLocaleString('en-IN')}
          </span>
        </div>
        {days.map((d, idx) => {
          const h = d.kcal === 0 ? 4 : Math.max(8, Math.min(100, (d.kcal / maxVal) * 100));
          const isSelected = selected === idx;
          return (
            <button
              key={`${d.label}-${idx}`}
              type="button"
              onClick={() => setSelected(isSelected ? null : idx)}
              onFocus={() => setSelected(idx)}
              onBlur={() => setSelected(null)}
              class="relative flex h-full flex-col justify-end rounded-[4px] focus-visible:outline-none"
              aria-label={`${d.label}: ${d.kcal} kcal`}
            >
              {isSelected && d.kcal > 0 && (
                <span class="absolute -top-[13px] left-1/2 -translate-x-1/2 font-mono text-[8.5px] tabular-nums text-[var(--accent)]">
                  {d.kcal.toLocaleString('en-IN')}
                </span>
              )}
              <span
                class="dash-rise block w-full rounded-[4px]"
                style={
                  {
                    height: `${h}%`,
                    background:
                      d.kcal === 0
                        ? 'var(--dash-edge-soft)'
                        : d.isToday
                          ? 'linear-gradient(180deg, color-mix(in srgb, var(--accent) 88%, #fff 12%), var(--accent))'
                          : 'linear-gradient(180deg, color-mix(in srgb, var(--text-muted) 42%, transparent), color-mix(in srgb, var(--text-muted) 26%, transparent))',
                    boxShadow: d.isToday ? '0 0 0 1px rgba(226,154,74,.45)' : 'none',
                    '--h': `${h}%`,
                    '--i': idx
                  } as Record<string, string | number>
                }
              />
            </button>
          );
        })}
      </div>
      <div class="mt-2 grid grid-cols-7 gap-2">
        {days.map((d, idx) => (
          <span
            key={`${d.label}-label-${idx}`}
            class={`text-center font-mono text-[8.5px] tracking-[0.08em] ${
              d.isToday ? 'font-semibold text-[var(--accent)]' : 'text-[var(--text-muted)]'
            }`}
          >
            {d.label.slice(0, 1)}
          </span>
        ))}
      </div>
    </div>
  );
}
