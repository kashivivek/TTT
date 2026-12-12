import type { RealtimeChannel } from "@supabase/supabase-js";
import { getSupabase } from "@/lib/supabase";
import { CODE_CHARS } from "./types";

// One Supabase Realtime channel per room: "trivia:<CODE>".
// The host screen runs the game; phones only send answers. Presence = who is in the room.

export function newCode(): string {
  return Array.from({ length: 4 }, () => CODE_CHARS[Math.floor(Math.random() * CODE_CHARS.length)]).join("");
}

export function cleanCode(value: string): string {
  return value
    .toUpperCase()
    .split("")
    .filter((c) => CODE_CHARS.includes(c))
    .join("")
    .slice(0, 4);
}

export function joinRoom(code: string, presenceKey: string): RealtimeChannel {
  return getSupabase().channel(`trivia:${code}`, {
    config: { broadcast: { self: false, ack: false }, presence: { key: presenceKey } },
  });
}

// Six clearly different colours (no near-duplicates side by side on the TV).
const PLAYER_COLORS = ["#338ced", "#e76624", "#00a888", "#d28e05", "#e24d8b", "#9887ef"];

export function colorFor(id: string): string {
  let h = 0;
  for (const ch of id) h = (h * 31 + ch.charCodeAt(0)) >>> 0;
  return PLAYER_COLORS[h % PLAYER_COLORS.length];
}

/** Stable per-device player id (kept only to rejoin the same game after a refresh). */
export function playerId(): string {
  const key = "ttt-trivia-player";
  let id = localStorage.getItem(key);
  if (!id) {
    id = crypto.randomUUID();
    localStorage.setItem(key, id);
  }
  return id;
}
