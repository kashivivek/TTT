"use client";

import { OPTION_STYLES } from "@/lib/trivia/types";

/**
 * The four answers. Each has a colour AND a shape (▲ ◆ ● ■), so colour is never the only cue.
 * Host: shows text and, after the reveal, which was right and how many picked each.
 * Phone: big tap targets.
 */
export default function Options({
  options,
  size = "host",
  answer = null,
  counts = null,
  chosen = null,
  disabled = false,
  onPick,
}: {
  options: string[];
  size?: "host" | "phone";
  answer?: number | null;
  counts?: number[] | null;
  chosen?: number | null;
  disabled?: boolean;
  onPick?: (i: number) => void;
}) {
  const revealed = answer !== null;
  return (
    <div className={`grid gap-3 ${size === "phone" ? "grid-cols-1 sm:grid-cols-2" : "grid-cols-2"}`}>
      {options.map((text, i) => {
        const s = OPTION_STYLES[i];
        const right = revealed && i === answer;
        const dim = (revealed && !right) || (chosen !== null && chosen !== i && !revealed);
        return (
          <button
            key={i}
            type="button"
            disabled={disabled || !onPick}
            onClick={() => onPick?.(i)}
            className={`relative flex items-center gap-3 rounded-2xl text-left font-bold text-white transition ${
              size === "phone" ? "min-h-[84px] px-5 py-4 text-lg" : "min-h-[72px] px-5 py-4 text-xl lg:text-2xl"
            } ${dim ? "opacity-35" : ""} ${right ? "ring-4 ring-white" : ""} ${onPick && !disabled ? "active:scale-[0.98]" : ""}`}
            style={{ background: s.color }}
            aria-label={`${s.shape} ${text}`}
          >
            <span className="text-2xl leading-none" aria-hidden>{s.shape}</span>
            <span className="flex-1">{text}</span>
            {right && <span className="text-2xl" aria-label="Correct answer">✓</span>}
            {counts && <span className="rounded-full bg-black/25 px-2.5 py-0.5 text-sm">{counts[i]}</span>}
          </button>
        );
      })}
    </div>
  );
}
