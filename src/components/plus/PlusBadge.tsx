"use client";

import { useState } from "react";
import { PLUS } from "@/lib/plus";
import PlusSheet from "./PlusSheet";

/** Gold "PLUS · Free for a limited time" chip. Tapping it explains TTT Plus. Never locks anything. */
export default function PlusBadge({ compact = false }: { compact?: boolean }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button
        type="button"
        onClick={(e) => {
          e.preventDefault();
          e.stopPropagation();
          setOpen(true);
        }}
        className="inline-flex shrink-0 items-center gap-1.5 rounded-full border border-accent-yellow/40 bg-accent-yellow/10 px-2.5 py-1 text-[11px] font-bold text-accent-yellow hover:bg-accent-yellow/20"
        aria-label={`${PLUS.name}: ${PLUS.offer}. Learn more`}
      >
        <span className="rounded-full bg-accent-yellow px-1.5 text-[10px] font-extrabold text-black">★ PLUS</span>
        {!compact && <span>{PLUS.offer}</span>}
      </button>
      {open && <PlusSheet onClose={() => setOpen(false)} />}
    </>
  );
}
