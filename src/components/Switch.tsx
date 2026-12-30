import { useState } from 'preact/hooks';

export function Switch({
  checked,
  onChange,
  label
}: {
  checked: boolean;
  onChange: (next: boolean) => void;
  label: string;
}) {
  // A short ring on the knob is the answer to the tap, so a toggle is never silent
  // even when nothing else on the screen changes.
  const [pulse, setPulse] = useState(0);
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      onClick={() => {
        setPulse((n) => n + 1);
        onChange(!checked);
      }}
      class="w-full min-h-[44px] flex items-center justify-between gap-3 text-left text-xs text-[var(--text-secondary)] py-1"
    >
      <span>{label}</span>
      <span
        aria-hidden="true"
        class={`relative inline-flex h-[31px] w-[51px] shrink-0 items-center rounded-full transition-colors duration-200 ${
          pulse > 0 ? 'switch-pulse' : ''
        } ${
          checked ? 'bg-[var(--accent)]' : 'bg-[var(--surface-raised)] border border-[var(--border-strong)]'
        }`}
      >
        <span
          key={pulse}
          class={`inline-block h-[27px] w-[27px] rounded-full bg-white shadow-sm transition-transform duration-200 ${
            checked ? 'translate-x-[22px]' : 'translate-x-[2px]'
          }`}
        />
      </span>
    </button>
  );
}
