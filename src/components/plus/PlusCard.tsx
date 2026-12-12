"use client";

import { useState } from "react";
import { PLUS } from "@/lib/plus";
import PlusSheet from "./PlusSheet";

/** Profile card: what TTT Plus includes and that it is free during launch. */
export default function PlusCard() {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        className="mt-6 w-full rounded-xl border border-accent-yellow/30 bg-gradient-to-br from-accent-yellow/15 to-transparent p-5 text-left hover:border-accent-yellow/60"
      >
        <div className="flex items-center justify-between gap-3">
          <div>
            <div className="inline-flex items-center gap-1.5 rounded-full bg-accent-yellow px-2 py-0.5 text-[10px] font-extrabold text-black">★ PLUS</div>
            <h2 className="mt-2 text-lg font-bold text-text-primary">{PLUS.name}: {PLUS.offer.toLowerCase()}</h2>
            <p className="text-sm text-text-muted">{PLUS.features.map((f) => (f.soon ? `${f.name} (soon)` : f.name)).join(" · ")}</p>
          </div>
          <span className="text-accent-yellow">→</span>
        </div>
      </button>
      {open && <PlusSheet onClose={() => setOpen(false)} />}
    </>
  );
}
