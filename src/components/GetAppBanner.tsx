"use client";

import { useEffect, useState } from "react";
import { isNativeApp } from "@/lib/native";
import { APP_STORE_LIVE, APP_STORE_URL, PLAY_STORE_URL } from "@/lib/site";

const DISMISS_KEY = "ttt-get-app-dismissed";

type Target = { os: "android" | "ios"; url: string; store: string };

/**
 * Phone browsers only: suggests the TTT app for this phone. Hidden inside the apps, on desktop and TVs,
 * and after it is closed. iPhone Safari uses Apple's own Smart App Banner (meta tag in layout.tsx) instead.
 */
function detect(): Target | null {
  const ua = navigator.userAgent;
  if (/Android/i.test(ua)) {
    if (/\b(TV|AFT\w*|BRAVIA|SMART-TV|GoogleTV|Chromecast)\b/i.test(ua)) return null; // TVs: the TV app is found on the TV itself
    return { os: "android", url: PLAY_STORE_URL, store: "Google Play" };
  }
  const iOS = /iPhone|iPod/i.test(ua);
  // Safari shows Apple's banner; other iPhone browsers (Chrome, Edge, Firefox) get ours.
  const safari = iOS && /Safari/i.test(ua) && !/CriOS|FxiOS|EdgiOS|OPiOS|GSA/i.test(ua);
  if (iOS && APP_STORE_LIVE && !safari) return { os: "ios", url: APP_STORE_URL, store: "the App Store" };
  return null;
}

export default function GetAppBanner() {
  const [target, setTarget] = useState<Target | null>(null);

  useEffect(() => {
    if (isNativeApp()) return;
    try {
      if (localStorage.getItem(DISMISS_KEY)) return;
    } catch {}
    setTarget(detect());
  }, []);

  if (!target) return null;

  const close = () => {
    try {
      localStorage.setItem(DISMISS_KEY, String(Date.now()));
    } catch {}
    setTarget(null);
  };

  return (
    <div className="sticky top-0 z-50 flex items-center gap-3 bg-[#1f1f1f] border-b border-white/10 px-3 py-2" role="region" aria-label="Get the app">
      <button onClick={close} aria-label="Close" className="text-text-secondary text-lg leading-none px-1">
        ×
      </button>
      <img src="/icons/icon-192.png" alt="" width={36} height={36} className="rounded-lg" />
      <div className="min-w-0 flex-1">
        <p className="text-sm font-bold leading-tight">TTT app</p>
        <p className="text-xs text-text-secondary leading-tight truncate">Free on {target.store}</p>
      </div>
      <a
        href={target.url}
        onClick={close}
        className="rounded-full bg-[#FFD200] text-black text-sm font-bold px-4 py-1.5 whitespace-nowrap"
      >
        Get
      </a>
    </div>
  );
}
