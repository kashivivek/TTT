"use client";

import { useEffect } from "react";
import { PLUS } from "@/lib/plus";

/** Explains TTT Plus and the launch offer. Closes on backdrop tap or Escape. */
export default function PlusSheet({ onClose }: { onClose: () => void }) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && onClose();
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  return (
    <div className="fixed inset-0 z-[100] flex items-end justify-center bg-black/60 sm:items-center" onClick={onClose} role="dialog" aria-modal="true" aria-label={PLUS.sheetTitle}>
      <div className="w-full max-w-md rounded-t-3xl border border-accent-yellow/30 bg-card-surface p-6 sm:rounded-3xl" onClick={(e) => e.stopPropagation()}>
        <div className="inline-flex items-center gap-1.5 rounded-full bg-accent-yellow px-2.5 py-1 text-[11px] font-extrabold tracking-wide text-black">
          ★ PLUS
        </div>
        <h2 className="mt-3 text-xl font-bold text-text-primary">{PLUS.sheetTitle}</h2>
        <p className="mt-2 text-sm text-text-muted">{PLUS.sheetBody}</p>
        <ul className="mt-4 space-y-3">
          {PLUS.features.map((f) => (
            <li key={f.id} className="flex gap-3">
              <span className="mt-0.5 text-accent-yellow">★</span>
              <div>
                <div className="text-sm font-semibold text-text-primary">
                  {f.name}
                  {f.soon && <span className="ml-2 rounded-full bg-white/10 px-2 py-0.5 text-[10px] font-semibold text-text-muted">Coming soon</span>}
                </div>
                <div className="text-xs text-text-muted">{f.description}</div>
              </div>
            </li>
          ))}
        </ul>
        <button onClick={onClose} className="mt-6 w-full rounded-full bg-accent-yellow py-3 font-bold text-black hover:brightness-110">
          Enjoy it free
        </button>
      </div>
    </div>
  );
}
