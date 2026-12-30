import { useEffect, useState } from 'preact/hooks';
import { useReducedMotion } from './motion';

/**
 * One place for "that worked" feedback. Anything that saves something calls
 * `toast(...)`; the host is mounted once in App, above every sheet, so a toast
 * fired from inside the quick-log sheet is still visible after it closes.
 */

export type ToastAction = { label: string; onClick: () => void };

export type ToastItem = {
  id: number;
  message: string;
  tone: 'default' | 'success' | 'danger';
  action?: ToastAction;
  ttl: number;
};

type Listener = (items: ToastItem[]) => void;

let items: ToastItem[] = [];
let nextId = 1;
const listeners = new Set<Listener>();
const timers = new Map<number, number>();

function publish() {
  const snapshot = items.slice();
  listeners.forEach((fn) => fn(snapshot));
}

function clearTimer(id: number) {
  const timer = timers.get(id);
  if (timer !== undefined) {
    window.clearTimeout(timer);
    timers.delete(id);
  }
}

export function dismissToast(id: number) {
  clearTimer(id);
  items = items.filter((t) => t.id !== id);
  publish();
}

export function toast(
  message: string,
  options: { tone?: ToastItem['tone']; action?: ToastAction; ttl?: number } = {}
): number {
  const id = nextId++;
  const item: ToastItem = {
    id,
    message,
    tone: options.tone ?? 'default',
    action: options.action,
    ttl: options.ttl ?? (options.action ? 6000 : 2200)
  };
  // Three at a time is enough to be seen; the oldest leaves to make room.
  items = [...items, item].slice(-3);
  publish();
  timers.set(
    id,
    window.setTimeout(() => dismissToast(id), item.ttl)
  );
  return id;
}

export function ToastHost() {
  const [current, setCurrent] = useState<ToastItem[]>(items);
  const reduced = useReducedMotion();

  useEffect(() => {
    listeners.add(setCurrent);
    return () => {
      listeners.delete(setCurrent);
    };
  }, []);

  if (current.length === 0) return null;

  return (
    <div
      class="fixed inset-x-0 bottom-0 z-[60] flex flex-col items-center gap-2 px-4 pb-[calc(5.5rem+env(safe-area-inset-bottom))] md:pb-6 pointer-events-none"
      role="status"
      aria-live="polite"
    >
      {current.map((t) => (
        <div
          key={t.id}
          class={`toast pointer-events-auto ${t.tone === 'success' ? 'toast-success' : ''} ${
            t.tone === 'danger' ? 'toast-danger' : ''
          } ${reduced ? 'toast-static' : ''}`}
        >
          {t.tone === 'success' && (
            <svg width="15" height="15" viewBox="0 0 16 16" aria-hidden="true" class="shrink-0">
              <path
                d="M3 8.5l3 3 7-7"
                fill="none"
                stroke="currentColor"
                stroke-width="1.8"
                stroke-linecap="round"
                stroke-linejoin="round"
                class="toast-check"
              />
            </svg>
          )}
          <span class="min-w-0 truncate">{t.message}</span>
          {t.action && (
            <button
              type="button"
              class="shrink-0 font-semibold text-[var(--accent)] px-1 -mr-1"
              onClick={() => {
                t.action?.onClick();
                dismissToast(t.id);
              }}
            >
              {t.action.label}
            </button>
          )}
        </div>
      ))}
    </div>
  );
}
