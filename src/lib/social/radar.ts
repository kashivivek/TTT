import { tmdbServer } from "@/lib/tmdb-server";
import type { RadarFormat, RadarPayload, RadarTitle } from "./types";

const MAX_TITLES = 6;
const MIN_TITLES = 3;
// Streaming services we are happy to name (matched against TMDB provider names).
const SERVICE_RE = /netflix|prime video|disney|hotstar|\bmax\b|hbo|apple tv|jio|zee5|sony ?liv|peacock|paramount|hulu/i;

interface DiscoverMovie { id: number; title: string; release_date?: string; poster_path?: string | null; popularity: number }
interface DiscoverTv { id: number; name: string; first_air_date?: string; poster_path?: string | null; popularity: number }
interface Providers { results?: Record<string, { flatrate?: { provider_name: string }[] }> }

const addDays = (iso: string, n: number) => new Date(Date.parse(`${iso}T00:00:00Z`) + n * 86_400_000).toISOString().slice(0, 10);
const label = (iso: string) => new Date(`${iso}T00:00:00Z`).toLocaleDateString("en-US", { month: "short", day: "numeric", timeZone: "UTC" });

/** Which Release Radar format runs on a given day (UTC). null = no radar post today. */
export function formatForDate(iso: string): RadarFormat | null {
  switch (new Date(`${iso}T00:00:00Z`).getUTCDay()) {
    case 1: return "out-this-week";
    case 4: return "coming-next-week";
    case 5: return "just-dropped";
    case 0: return "trending-now";
    default: return null;
  }
}

export function windowFor(format: RadarFormat, today: string): { from: string; to: string } {
  if (format === "trending-now") return { from: addDays(today, -6), to: today };
  if (format === "out-this-week") return { from: today, to: addDays(today, 6) };
  if (format === "coming-next-week") return { from: addDays(today, 4), to: addDays(today, 10) }; // next Mon-Sun (run on Thursday)
  return { from: addDays(today, -6), to: today };
}

async function serviceFor(type: "movie" | "tv", id: number, region: string): Promise<string | null> {
  try {
    const p = await tmdbServer<Providers>(`/${type}/${id}/watch/providers`, 3600);
    const names = p.results?.[region]?.flatrate?.map((f) => f.provider_name) ?? [];
    const hit = names.find((n) => SERVICE_RE.test(n));
    if (hit) return hit;
    // Not released yet: TMDB has no provider data, so fall back to the show's network (e.g. Netflix originals).
    if (type === "tv") {
      const d = await tmdbServer<{ networks?: { name: string }[] }>(`/tv/${id}`, 3600);
      return d.networks?.map((n) => n.name).find((n) => SERVICE_RE.test(n)) ?? null;
    }
    return null;
  } catch {
    return null;
  }
}

async function buildTrending(region: string, today: string, blocked: Set<number>): Promise<RadarPayload | null> {
  // Alternate movies and shows week by week.
  const week = Math.floor(Date.parse(`${today}T00:00:00Z`) / (7 * 86_400_000));
  const media: "movie" | "tv" = week % 2 === 0 ? "movie" : "tv";
  const list = await tmdbServer<{ results: (DiscoverMovie & DiscoverTv)[] }>(`/trending/${media}/week`, 3600).catch(() => ({ results: [] }));
  const candidates = list.results.filter((r) => r.poster_path && !blocked.has(r.id)).slice(0, 14);
  // Name the service only when TMDB lists it for this region; for India this also drops titles nobody there can watch.
  const services = await Promise.all(candidates.map((c) => serviceFor(media, c.id, region)));
  const picked = candidates
    .map((c, i) => ({ c, service: services[i] }))
    .filter((x) => region === "US" || x.service)
    .slice(0, 5);
  if (picked.length < MIN_TITLES) return null;
  const titles: RadarTitle[] = picked.map((x, i) => ({
    id: x.c.id, type: media, title: x.c.title || x.c.name || "", date: "", service: x.service || "Trending", poster: x.c.poster_path!, rank: i + 1,
  }));
  return { format: "trending-now", region, rangeLabel: "This week", media, titles };
}

export async function buildRadar(
  format: RadarFormat,
  region: string,
  today: string,
  blocked: Set<number>
): Promise<RadarPayload | null> {
  if (format === "trending-now") return buildTrending(region, today, blocked);
  const { from, to } = windowFor(format, today);
  const movieQuery = (types: string) =>
    tmdbServer<{ results: DiscoverMovie[] }>(
      `/discover/movie?region=${region}&with_release_type=${types}&release_date.gte=${from}&release_date.lte=${to}&sort_by=popularity.desc&include_adult=false`,
      3600
    ).catch(() => ({ results: [] as DiscoverMovie[] }));
  const [theatrical, digital, shows] = await Promise.all([
    movieQuery("3"),
    movieQuery("4"),
    tmdbServer<{ results: DiscoverTv[] }>(
      `/discover/tv?first_air_date.gte=${from}&first_air_date.lte=${to}&sort_by=popularity.desc&include_adult=false`,
      3600
    ).catch(() => ({ results: [] as DiscoverTv[] })),
  ]);

  const theatricalIds = new Set(theatrical.results.map((m) => m.id));
  const movies = { results: [...theatrical.results.slice(0, 8), ...digital.results.slice(0, 8)] };
  const candidates = [
    ...movies.results.map((m) => ({ type: "movie" as const, id: m.id, title: m.title, date: m.release_date || "", poster: m.poster_path || "", pop: m.popularity })),
    ...shows.results.slice(0, 12).map((s) => ({ type: "tv" as const, id: s.id, title: s.name, date: s.first_air_date || "", poster: s.poster_path || "", pop: s.popularity })),
  ]
    .filter((c) => c.poster && c.date >= from && c.date <= to && !blocked.has(c.id))
    .sort((a, b) => b.pop - a.pop)
    .slice(0, 16);

  const resolved = await Promise.all(candidates.map((c) => serviceFor(c.type, c.id, region)));
  const titles: RadarTitle[] = [];
  candidates.forEach((c, i) => {
    let service = resolved[i];
    // Only name a service when TMDB lists it for this region. Theatrical movies may show "In theaters" except for "just dropped".
    if (!service && c.type === "movie") {
      if (theatricalIds.has(c.id)) service = format === "just-dropped" ? null : "In theaters";
      else service = "Digital release"; // digital-only: provider unknown
    }
    if (!service) return;
    if (titles.some((t) => t.id === c.id && t.type === c.type)) return;
    titles.push({ id: c.id, type: c.type, title: c.title, date: c.date, service, poster: c.poster });
  });

  const top = titles.slice(0, MAX_TITLES);
  if (top.length < MIN_TITLES) return null;
  return { format, region, rangeLabel: `${label(from)} - ${label(to)}`, titles: top };
}
