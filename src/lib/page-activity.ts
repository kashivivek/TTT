// Native Android mirror: native/android/.../data/Extras.kt (Analytics.pageKey uses the same screen keys).
import { getSupabase } from "./supabase";
import { appPlatform } from "./native";
import { isTvMode } from "./tv";

/**
 * Screen name used by the admin console. Web and app URLs map to the same key
 * (/shows/123 and /show?id=123 are both "/show"); dashboard tabs count as their own screens.
 */
export function pageKey(pathname: string, tab: string | null): string {
  const p = (pathname.toLowerCase().replace(/\/+$/, "") || "/").replace(/\.html$/, "");
  if (p === "/show" || p.startsWith("/shows/")) return "/show";
  if (p === "/movie" || p.startsWith("/movies/")) return "/movie";
  if (p.startsWith("/share")) return "/share";
  if (p === "/dashboard") return `/dashboard/${(tab || "shows").toLowerCase().replace(/[^a-z]/g, "").slice(0, 20) || "shows"}`;
  return p;
}

let last = { key: "", at: 0 };

/** First-party, aggregated page log (see supabase/migrations/20261211000000_admin_analytics.sql). Fire and forget. */
export function logPageView(pathname: string, tab: string | null) {
  if (typeof window === "undefined") return;
  const key = pageKey(pathname, tab);
  const now = Date.now();
  if (key === last.key && now - last.at < 30_000) return; // ignore quick re-renders of the same screen
  last = { key, at: now };
  try {
    const platform = isTvMode() ? "tv" : appPlatform();
    getSupabase()
      .rpc("log_page_view", { p_path: key, p_platform: platform })
      .then(() => undefined, () => undefined);
  } catch {
    // Analytics must never break the app.
  }
}
