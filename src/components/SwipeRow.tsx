import { useRef, useState } from 'preact/hooks';
import type { ComponentChildren } from 'preact';
import { useReducedMotion } from './motion';

/**
 * Swipe a row left to delete it. It is the one gesture here: it saves a tap on
 * the most repeated action in the app, and it never replaces a visible control -
 * the delete button stays where it was for anyone who prefers it.
 */
export function SwipeRow({
  children,
  onDelete,
  label,
  disabled = false
}: {
  children: ComponentChildren;
  onDelete: () => void;
  label: string;
  disabled?: boolean;
}) {
  const reduced = useReducedMotion();
  const [dx, setDx] = useState(0);
  const [dragging, setDragging] = useState(false);
  const startRef = useRef<{ x: number; y: number } | null>(null);
  const axisRef = useRef<'none' | 'x' | 'y'>('none');
  const suppressClickRef = useRef(false);
  const committedRef = useRef(false);

  const THRESHOLD = 84;
  const MAX = 120;

  const reset = () => {
    startRef.current = null;
    axisRef.current = 'none';
    setDragging(false);
    setDx(0);
  };

  if (reduced || disabled) {
    return <>{children}</>;
  }

  const onPointerDown = (e: PointerEvent) => {
    if (e.pointerType === 'mouse' && e.button !== 0) return;
    startRef.current = { x: e.clientX, y: e.clientY };
    axisRef.current = 'none';
    suppressClickRef.current = false;
    committedRef.current = false;
  };

  const onPointerMove = (e: PointerEvent) => {
    const start = startRef.current;
    if (!start) return;
    const moveX = e.clientX - start.x;
    const moveY = e.clientY - start.y;
    if (axisRef.current === 'none') {
      if (Math.abs(moveX) > 10 && Math.abs(moveX) > Math.abs(moveY) * 1.4) {
        axisRef.current = 'x';
        setDragging(true);
        (e.currentTarget as HTMLElement).setPointerCapture?.(e.pointerId);
      } else if (Math.abs(moveY) > 10) {
        // Vertical intent: let the page scroll.
        startRef.current = null;
        return;
      } else {
        return;
      }
    }
    if (axisRef.current !== 'x') return;
    suppressClickRef.current = true;
    const next = Math.min(0, Math.max(-MAX, moveX));
    setDx(next);
  };

  const onPointerUp = () => {
    const start = startRef.current;
    if (!start) {
      reset();
      return;
    }
    const passed = dx <= -THRESHOLD;
    setDragging(false);
    startRef.current = null;
    if (passed && !committedRef.current) {
      committedRef.current = true;
      setDx(-420);
      window.setTimeout(() => {
        onDelete();
        setDx(0);
      }, 160);
      return;
    }
    setDx(0);
    axisRef.current = 'none';
  };

  const onClickCapture = (e: MouseEvent) => {
    if (suppressClickRef.current) {
      e.preventDefault();
      e.stopPropagation();
      suppressClickRef.current = false;
    }
  };

  return (
    <div class="swipe-track" aria-label={label}>
      <div class="swipe-actions" aria-hidden="true">
        <svg width="15" height="15" viewBox="0 0 16 16">
          <path
            d="M3 4.5h10M6 4.5V3h4v1.5M4.5 4.5l.6 8h5.8l.6-8"
            fill="none"
            stroke="currentColor"
            stroke-width="1.3"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
        </svg>
        <span>Delete</span>
      </div>
      <div
        class={`swipe-content ${dragging ? 'dragging' : ''}`}
        style={{ transform: `translateX(${dx}px)` }}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={onPointerUp}
        onClickCapture={onClickCapture}
      >
        {children}
      </div>
    </div>
  );
}
