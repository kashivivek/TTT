// Server-only: builds a set of trivia questions from TMDB data.
// Every right answer is read from TMDB; nothing is generated or guessed.
import { tmdbServer } from "@/lib/tmdb-server";
import type { PackId, Question } from "./types";

const IMG = "https://image.tmdb.org/t/p/w1280";

interface ListItem {
  id: number;
  media_type?: "movie" | "tv" | "person";
  title?: string;
  name?: string;
  release_date?: string;
  first_air_date?: string;
  vote_average?: number;
  vote_count?: number;
  popularity?: number;
}

interface Title {
  id: number;
  type: "movie" | "tv";
  name: string;
  year: number | null;
  rating: number;
  votes: number;
  backdrop: string | null; // textless still
  cast: { actor: string; character: string }[];
  network: string | null;
  seasons: number | null;
}

const shuffle = <T,>(a: T[]): T[] => {
  const b = [...a];
  for (let i = b.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [b[i], b[j]] = [b[j], b[i]];
  }
  return b;
};

function withOptions(prompt: Omit<Question, "options" | "answer">, correct: string, wrong: string[]): Question | null {
  const distinct = Array.from(new Set(wrong.filter((w) => w && w !== correct)));
  if (distinct.length < 3) return null;
  const options = shuffle([correct, ...shuffle(distinct).slice(0, 3)]);
  return { ...prompt, options, answer: options.indexOf(correct) };
}

type Ref = { id: number; type: "movie" | "tv" };

// Franchise packs are fixed TMDB ids (checked by hand), so they never drift to look-alike titles.
const FIXED: Partial<Record<PackId, Ref[]>> = {
  doomsday: [
    { id: 1003596, type: "movie" }, // Avengers: Doomsday
    { id: 24428, type: "movie" }, // The Avengers
    { id: 99861, type: "movie" }, // Avengers: Age of Ultron
    { id: 271110, type: "movie" }, // Captain America: Civil War
    { id: 299536, type: "movie" }, // Avengers: Infinity War
    { id: 299534, type: "movie" }, // Avengers: Endgame
    { id: 986056, type: "movie" }, // Thunderbolts*
    { id: 617126, type: "movie" }, // The Fantastic Four: First Steps
    { id: 822119, type: "movie" }, // Captain America: Brave New World
  ],
  dune: [
    { id: 438631, type: "movie" }, // Dune (2021)
    { id: 693134, type: "movie" }, // Dune: Part Two
    { id: 1170608, type: "movie" }, // Dune: Part Three
    { id: 841, type: "movie" }, // Dune (1984)
    { id: 90228, type: "tv" }, // Dune: Prophecy
    { id: 19566, type: "tv" }, // Frank Herbert's Dune (2000)
    { id: 9156, type: "tv" }, // Frank Herbert's Children of Dune
  ],
};

async function listFor(pack: PackId, ids: string[]): Promise<Ref[]> {
  if (FIXED[pack]) return FIXED[pack]!;
  const pages = async (endpoint: string, type?: "movie" | "tv") => {
    const sep = endpoint.includes("?") ? "&" : "?";
    const results = await Promise.all(
      [1, 2].map((p) => tmdbServer<{ results: ListItem[] }>(`${endpoint}${sep}page=${p}`, 6 * 3600).catch(() => ({ results: [] })))
    );
    return results
      .flatMap((r) => r.results)
      .filter((r) => (type ? true : r.media_type === "movie" || r.media_type === "tv"))
      .map((r) => ({ id: r.id, type: (type || r.media_type) as "movie" | "tv" }));
  };
  switch (pack) {
    case "bollywood":
      return pages("/discover/movie?with_original_language=hi&sort_by=popularity.desc&vote_count.gte=50", "movie");
    case "sitcoms":
      return pages("/discover/tv?with_genres=35&with_original_language=en&sort_by=vote_count.desc", "tv");
    case "marvel":
      return pages("/discover/movie?with_companies=420&sort_by=popularity.desc&vote_count.gte=100", "movie");
    case "watchlist":
    case "custom":
      return ids
        .map((s) => s.split(":"))
        .filter(([t, n]) => (t === "tv" || t === "movie") && /^\d+$/.test(n))
        .map(([t, n]) => ({ id: Number(n), type: t as "movie" | "tv" }));
    default:
      return pages("/trending/all/week");
  }
}

// Not quiz material: documentaries, news, reality and talk shows (real people), and titles about real crimes.
const SKIP_GENRES = new Set([99, 10763, 10764, 10767]);
const SKIP_NAME = /\b(murder|murders|killer|killing|massacre)\b/i;
const NOT_A_ROLE = /\b(self|himself|herself|host|co-host|judge|narrator|contestant|guest|presenter|anchor)\b/i;

async function details(ref: { id: number; type: "movie" | "tv" }): Promise<Title | null> {
  try {
    const credits = ref.type === "tv" ? "aggregate_credits" : "credits";
    const d = await tmdbServer<Record<string, any>>(
      `/${ref.type}/${ref.id}?append_to_response=${credits},images&include_image_language=null`,
      24 * 3600
    );
    const genres: number[] = (d.genres || []).map((g: { id: number }) => g.id);
    if (d.adult || genres.some((g) => SKIP_GENRES.has(g)) || SKIP_NAME.test(String(d.title || d.name || ""))) return null;
    const date: string = (ref.type === "tv" ? d.first_air_date : d.release_date) || "";
    const textless = (d.images?.backdrops || []).find((b: { iso_639_1: string | null }) => b.iso_639_1 === null);
    const rawCast: any[] = (ref.type === "tv" ? d.aggregate_credits?.cast : d.credits?.cast) || [];
    const cast = rawCast
      .slice(0, 8)
      .map((c) => ({
        actor: String(c.name || ""),
        character: String(ref.type === "tv" ? c.roles?.[0]?.character || "" : c.character || "")
          .replace(/\s*\(voice\)/i, "")
          .split(" / ")[0]
          .trim(),
      }))
      .filter((c) => c.actor && c.character && !NOT_A_ROLE.test(c.character) && c.character.length <= 40);
    return {
      id: ref.id,
      type: ref.type,
      name: String(ref.type === "tv" ? d.name : d.title),
      year: date ? Number(date.slice(0, 4)) : null,
      rating: Number(d.vote_average || 0),
      votes: Number(d.vote_count || 0),
      backdrop: textless ? `${IMG}${textless.file_path}` : null,
      cast,
      network: ref.type === "tv" ? d.networks?.[0]?.name || null : null,
      // Only seasons that have aired (TMDB lists announced seasons too).
      seasons:
        ref.type === "tv"
          ? (d.seasons || []).filter((x: { season_number: number; air_date: string | null }) => x.season_number > 0 && x.air_date && x.air_date <= new Date().toISOString().slice(0, 10)).length || null
          : null,
    };
  } catch {
    return null;
  }
}

export async function buildQuestions(pack: PackId, count: number, ids: string[] = [], blocked: Set<number> = new Set()): Promise<Question[]> {
  const refs = shuffle((await listFor(pack, ids)).filter((r) => !blocked.has(r.id))).slice(0, 18);
  const titles = (await Promise.all(refs.map(details))).filter((t): t is Title => !!t && !!t.name);
  if (titles.length < 4) return [];
  // Same name twice (Dune 1984 and Dune 2021): add the year so every question has one right answer.
  const seenNames = new Map<string, number>();
  for (const t of titles) seenNames.set(t.name, (seenNames.get(t.name) || 0) + 1);
  for (const t of titles) if ((seenNames.get(t.name) || 0) > 1 && t.year) t.name = `${t.name} (${t.year})`;
  // Few titles (franchise packs, narrow prompts): ask more cast and character questions per title.
  const perTitle = titles.length < 8 ? 3 : 1;

  const names = titles.map((t) => t.name);
  const actors = Array.from(new Set(titles.flatMap((t) => t.cast.map((c) => c.actor))));
  const networks = Array.from(new Set(titles.map((t) => t.network).filter((n): n is string => !!n && n !== n.toLowerCase())));
  const byKind: Question[][] = [[], [], [], [], []];

  for (const t of shuffle(titles)) {
    // Guess the title from a textless still
    if (t.backdrop) {
      const q = withOptions({ kind: "still", prompt: "Which title is this?", image: t.backdrop, blur: true }, t.name, names);
      if (q) byKind[0].push(q);
    }
    // Who plays a character / who does an actor play
    // Top-billed roles only (players know the leads), a few more when a pack has few titles.
    const roles = shuffle(t.cast.slice(0, perTitle > 1 ? 6 : 3)).slice(0, perTitle);
    roles.forEach((role, n) => {
      const others = actors.filter((a) => !t.cast.some((c) => c.actor === a));
      const q = withOptions(
        { kind: "cast", prompt: `Who plays ${role.character} in ${t.name}?`, image: t.backdrop, blur: false },
        role.actor,
        others
      );
      if (q) byKind[1].push(q);
      if (perTitle > 1 && n < 2) {
        const otherRoles = t.cast.filter((c) => c.actor !== role.actor).map((c) => c.character);
        const pool = otherRoles.length >= 3 ? otherRoles : [...otherRoles, ...titles.flatMap((x) => x.cast.map((c) => c.character))];
        const c = withOptions(
          { kind: "character", prompt: `Who does ${role.actor} play in ${t.name}?`, image: t.backdrop, blur: false },
          role.character,
          pool.filter((ch) => ch.toLowerCase() !== role.character.toLowerCase())
        );
        if (c) byKind[1].push(c);
      }
    });
    // Release year
    if (t.year && !t.name.endsWith(`(${t.year})`)) {
      const wrong = shuffle([-4, -3, -2, -1, 1, 2, 3, 4].map((d) => String(t.year! + d)).filter((y) => Number(y) <= new Date().getFullYear() + 1));
      const q = withOptions(
        { kind: "year", prompt: `When did ${t.name} first come out?`, image: t.backdrop, blur: false },
        String(t.year),
        wrong
      );
      if (q) byKind[2].push(q);
    }
    // Network (TV) or season count
    if (t.network && networks.includes(t.network) && networks.length >= 4) {
      const q = withOptions({ kind: "network", prompt: `Where did ${t.name} first air?`, image: t.backdrop, blur: false }, t.network, networks);
      if (q) byKind[3].push(q);
    } else if (t.seasons && t.seasons > 1) {
      const wrong = [t.seasons - 2, t.seasons - 1, t.seasons + 1, t.seasons + 2].filter((n) => n > 0).map(String);
      const q = withOptions({ kind: "seasons", prompt: `How many seasons does ${t.name} have?`, image: t.backdrop, blur: false }, String(t.seasons), wrong);
      if (q) byKind[3].push(q);
    }
  }

  // Highest rated of four well-known titles (ratings at least 0.3 apart so the answer is clear)
  const rated = shuffle(titles.filter((t) => t.votes >= 200));
  for (let i = 0; i + 4 <= rated.length && byKind[4].length < 3; i += 4) {
    const four = rated.slice(i, i + 4).sort((a, b) => b.rating - a.rating);
    if (four[0].rating - four[1].rating < 0.3) continue;
    const options = shuffle(four.map((t) => t.name));
    byKind[4].push({ kind: "rating", prompt: "Which of these has the highest TMDB rating?", image: null, blur: false, options, answer: options.indexOf(four[0].name) });
  }

  // Mix kinds round-robin, never the same title twice in a row
  const out: Question[] = [];
  const order = [0, 1, 2, 0, 3, 1, 4, 0, 2, 1];
  let k = 0;
  while (out.length < count && byKind.some((b) => b.length)) {
    const bucket = byKind[order[k % order.length]];
    k++;
    const q = bucket.shift();
    if (q) out.push(q);
  }
  return out;
}
