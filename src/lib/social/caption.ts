import type { RadarPayload } from "./types";
import { SITE_URL, PLAY_STORE_URL } from "@/lib/site";

const DEFAULT_GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
const DEFAULT_GROQ_MODEL = "openai/gpt-oss-20b";

const HEADLINE: Record<RadarPayload["format"], (region: string, n: number) => string> = {
  "out-this-week": (r) => `New this week${r === "IN" ? " in India" : ""}: what to watch`,
  "coming-next-week": (r) => `Coming next week${r === "IN" ? " in India" : ""}: add these to your list`,
  "just-dropped": (r) => `Just dropped${r === "IN" ? " in India" : ""}: have you watched these yet?`,
  "trending-now": (r, n) => `Trending${r === "IN" ? " in India" : ""} this week: the top ${n} everyone is watching`,
};

const QUESTION: Record<RadarPayload["format"], string> = {
  "out-this-week": "Which one are you watching first? Tell us below.",
  "coming-next-week": "Which one are you most excited for? Tell us below.",
  "just-dropped": "Watched any of these already? Tell us below.",
  "trending-now": "Which one is actually worth your time? Tell us below.",
};

function dayLabel(iso: string) {
  return new Date(`${iso}T00:00:00Z`).toLocaleDateString("en-US", { weekday: "short", month: "short", day: "numeric", timeZone: "UTC" });
}

/** Optional one-line hook from Groq, using only the given titles. Returns null on any failure. */
async function groqHook(p: RadarPayload): Promise<string | null> {
  const key = process.env.GROQ_API_KEY;
  if (!key) return null;
  try {
    const res = await fetch(process.env.GROQ_API_URL || DEFAULT_GROQ_URL, {
      method: "POST",
      headers: { Authorization: `Bearer ${key}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        model: process.env.GROQ_MODEL || DEFAULT_GROQ_MODEL,
        temperature: 0.8,
        max_tokens: 600,
        messages: [
          {
            role: "system",
            content:
              "You write one scroll-stopping Instagram opening line (max 90 characters, at most one emoji) for a TV and movie release roundup. Use ONLY the titles given. No spoilers, no invented facts, never mention 'TV Time'. Reply with the line only.",
          },
          { role: "user", content: `Roundup: ${HEADLINE[p.format](p.region, p.titles.length)}. Titles: ${p.titles.map((t) => `${t.title} (${t.service})`).join(", ")}` },
        ],
      }),
    });
    if (!res.ok) return null;
    const json = await res.json();
    const text = String(json?.choices?.[0]?.message?.content ?? "").trim().split("\n")[0].replace(/^["']|["']$/g, "");
    return text && text.length <= 140 && !/tv time/i.test(text) ? text : null;
  } catch {
    return null;
  }
}

export async function writeCaption(p: RadarPayload): Promise<{ caption: string; hashtags: string[] }> {
  const hook = (await groqHook(p)) ?? HEADLINE[p.format](p.region, p.titles.length);
  const lines = p.titles.map((t) =>
    p.format === "trending-now"
      ? `${t.rank}. ${t.title}${t.service !== "Trending" ? ` - ${t.service}` : ""}`
      : `• ${t.title} - ${t.service}, ${dayLabel(t.date)}`
  );
  const caption = [
    hook,
    "",
    ...lines,
    "",
    QUESTION[p.format],
    "",
    "Track it free: download TTT (link in bio).",
    `${SITE_URL.replace(/^https?:\/\//, "")}`,
    "",
    "Posters and data: TMDB.",
  ].join("\n");

  const services = Array.from(new Set(p.titles.map((t) => t.service)))
    .filter((s) => s !== "In theaters" && s !== "Digital release" && s !== "Trending")
    .map((s) => "#" + s.toLowerCase().replace(/[^a-z0-9]/g, ""));
  const regional = p.region === "IN" ? ["#indiaott", "#bollywood"] : ["#streaming"];
  const hashtags = Array.from(new Set(["#tvshows", "#movies", "#newrelease", "#watchlist", ...services, ...regional])).slice(0, 10);
  return { caption, hashtags };
}

export const FB_LINK = PLAY_STORE_URL;
