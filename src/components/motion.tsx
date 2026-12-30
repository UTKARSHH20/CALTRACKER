import { useEffect, useRef, useState } from 'preact/hooks';
import type { ComponentChildren } from 'preact';
import { fmt } from './ui';

/**
 * Motion helpers shared by every screen.
 *
 * Two rules hold everywhere in this file:
 *  - the system's reduce-motion setting wins; when it is on, numbers snap, sheets
 *    unmount immediately and nothing animates,
 *  - animation never blocks input. Every value here is presentation only.
 */

const REDUCE_QUERY = '(prefers-reduced-motion: reduce)';

export function prefersReducedMotion(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false;
  return window.matchMedia(REDUCE_QUERY).matches;
}

/** Live reduce-motion preference, so a change in system settings applies without a reload. */
export function useReducedMotion(): boolean {
  const [reduced, setReduced] = useState(prefersReducedMotion);
  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    const mq = window.matchMedia(REDUCE_QUERY);
    const onChange = () => setReduced(mq.matches);
    setReduced(mq.matches);
    if (typeof mq.addEventListener === 'function') {
      mq.addEventListener('change', onChange);
      return () => mq.removeEventListener('change', onChange);
    }
    // Safari before 14 only had the deprecated listener.
    mq.addListener(onChange);
    return () => mq.removeListener(onChange);
  }, []);
  return reduced;
}

const easeOutCubic = (t: number) => 1 - Math.pow(1 - t, 3);

/**
 * A number that travels to its next value instead of jumping. The first render
 * shows the value as given, so opening a screen does not count up from zero.
 */
export function useAnimatedNumber(
  value: number,
  { duration = 420, disabled = false }: { duration?: number; disabled?: boolean } = {}
): number {
  const reduced = useReducedMotion();
  const safe = Number.isFinite(value) ? value : 0;
  const [shown, setShown] = useState(safe);
  const fromRef = useRef(safe);
  const frameRef = useRef<number | null>(null);
  const startedRef = useRef(0);

  useEffect(() => {
    if (reduced || disabled || duration <= 0) {
      fromRef.current = safe;
      setShown(safe);
      return;
    }
    const from = fromRef.current;
    if (from === safe) return;
    startedRef.current = 0;
    const step = (now: number) => {
      if (!startedRef.current) startedRef.current = now;
      const t = Math.min(1, (now - startedRef.current) / duration);
      const next = from + (safe - from) * easeOutCubic(t);
      setShown(next);
      fromRef.current = next;
      if (t < 1) {
        frameRef.current = window.requestAnimationFrame(step);
      } else {
        fromRef.current = safe;
        setShown(safe);
        frameRef.current = null;
      }
    };
    frameRef.current = window.requestAnimationFrame(step);
    return () => {
      if (frameRef.current !== null) window.cancelAnimationFrame(frameRef.current);
      frameRef.current = null;
    };
  }, [safe, duration, disabled, reduced]);

  return shown;
}

/** Same formatter as the rest of the app, applied to a travelling value. */
export function AnimatedNumber({
  value,
  digits = 0,
  class: className = '',
  duration,
  suffix
}: {
  value: number;
  digits?: number;
  class?: string;
  duration?: number;
  suffix?: string;
}) {
  const shown = useAnimatedNumber(value, { duration });
  return (
    <span class={`tabular-nums ${className}`}>
      {fmt(shown, digits)}
      {suffix}
    </span>
  );
}

export type PresenceState = 'closed' | 'opening' | 'open' | 'closing';

/**
 * Keeps a sheet mounted long enough to play its exit, then lets it go.
 * With reduce-motion on, the exit is skipped and the sheet unmounts at once.
 */
export function usePresence(open: boolean, exitMs = 220): { mounted: boolean; closing: boolean } {
  const reduced = useReducedMotion();
  const [mounted, setMounted] = useState(open);
  const [closing, setClosing] = useState(false);

  useEffect(() => {
    if (open) {
      setMounted(true);
      setClosing(false);
      return;
    }
    if (!mounted) return;
    if (reduced) {
      setMounted(false);
      setClosing(false);
      return;
    }
    setClosing(true);
    const timer = window.setTimeout(() => {
      setMounted(false);
      setClosing(false);
    }, exitMs);
    return () => window.clearTimeout(timer);
  }, [open, mounted, exitMs, reduced]);

  return { mounted: mounted || open, closing: closing && !open };
}

/** Fires once, on the next frame after mount, for one-shot entrance classes. */
export function useEntered(disabled = false): boolean {
  const [entered, setEntered] = useState(disabled);
  useEffect(() => {
    if (disabled) return;
    const id = window.requestAnimationFrame(() => setEntered(true));
    return () => window.cancelAnimationFrame(id);
  }, [disabled]);
  return entered;
}

/**
 * A short press-scale wrapper for surfaces that are not <button>s (cards,
 * rows, tiles) so touch and mouse get the same "it took the press" answer.
 */
export function Pressable({
  children,
  class: className = '',
  as = 'div',
  disabled = false,
  ...rest
}: {
  children?: ComponentChildren;
  class?: string;
  as?: 'div' | 'button';
  disabled?: boolean;
} & Record<string, unknown>) {
  const Tag = as as 'div';
  return (
    <Tag
      class={`pressable ${className}`}
      data-disabled={disabled ? 'true' : undefined}
      {...rest}
    >
      {children}
    </Tag>
  );
}
