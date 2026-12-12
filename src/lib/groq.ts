// Server-only: the Groq call behind Explore's AI suggestions and Trivia Party's custom quizzes.
const DEFAULT_GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
const DEFAULT_GROQ_MODEL = "openai/gpt-oss-20b";
const FALLBACK_MODELS = ["openai/gpt-oss-20b", "llama-3.3-70b-versatile", "openai/gpt-oss-120b"];

export type TitlesResult = { titles: string[] } | { error: string; status: number };

function extractJsonArray(text: string): unknown[] | null {
  const match = text.match(/\[[\s\S]*\]/);
  if (!match) return null;
  try {
    const parsed = JSON.parse(match[0]);
    return Array.isArray(parsed) ? parsed : null;
  } catch {
    return null;
  }
}

/** Sends a prompt that asks for a JSON array of titles; returns the titles. */
export async function askGroqForTitles(prompt: string): Promise<TitlesResult> {
  const groqApiKey = process.env.GROQ_API_KEY;
  const groqApiUrl = process.env.GROQ_API_URL || DEFAULT_GROQ_URL;
  const groqModel = process.env.GROQ_MODEL || DEFAULT_GROQ_MODEL;
  if (!groqApiKey) return { error: "GROQ_API_KEY is not configured", status: 500 };

  // gpt-oss models "think" first and those tokens count toward the limit, so keep reasoning short.
  const callGroq = (model: string) => {
    const isReasoningModel = /gpt-oss|qwen3|deepseek-r1/i.test(model);
    return fetch(groqApiUrl, {
      method: "POST",
      headers: { Authorization: `Bearer ${groqApiKey}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        model,
        messages: [{ role: "user", content: prompt }],
        temperature: 0.7,
        max_completion_tokens: isReasoningModel ? 4000 : 1000,
        ...(isReasoningModel && { reasoning_effort: "low" }),
      }),
    });
  };

  // Groq retires models regularly; fall back so a stale GROQ_MODEL can't break the feature.
  const models = Array.from(new Set([groqModel, ...FALLBACK_MODELS]));
  let res = await callGroq(models[0]);
  let json = await res.json().catch(() => null);
  for (const model of models.slice(1)) {
    const retired = res.status === 404 || json?.error?.code === "model_decommissioned";
    if (res.ok || !retired) break;
    console.error("Groq model unavailable, falling back", json?.error?.message);
    res = await callGroq(model);
    json = await res.json().catch(() => null);
  }

  if (!res.ok) {
    console.error("Groq request failed", res.status, groqModel, JSON.stringify(json?.error ?? json).slice(0, 300));
    return res.status === 429 ? { error: "AI is busy, try again shortly", status: 429 } : { error: "AI provider error", status: 502 };
  }

  const choice = json?.choices?.[0];
  const text: string = choice?.message?.content || "";
  const titles = (extractJsonArray(text) || []).filter((t): t is string => typeof t === "string" && t.length > 0 && t.length < 200);
  if (titles.length === 0) {
    console.error("Groq returned no titles", groqModel, choice?.finish_reason, JSON.stringify(text).slice(0, 200));
    return { error: "AI returned no titles", status: 502 };
  }
  return { titles };
}

export interface TmdbMatch {
  id: number;
  media_type: "tv" | "movie";
  title: string;
  backdrop_path: string | null;
  overview: string;
  release_date: string;
}

const norm = (s: string) =>
  s
    .toLowerCase()
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/&/g, "and")
    .replace(/[^a-z0-9]+/g, "");

/**
 * Looks each title up on TMDB and keeps the most popular movie/TV match (deduplicated).
 * strict: titles may end in "(YYYY)"; keep only a result whose name and year agree, so a loose search hit never sneaks in.
 */
export async function resolveTitles(titles: string[], limit: number, strict = false): Promise<TmdbMatch[]> {
  const key = process.env.TMDB_API_KEY;
  if (!key) return [];
  const wanted = titles.slice(0, limit).map((raw) => {
    const m = raw.match(/^(.*?)\s*\((\d{4})\)\s*$/);
    return strict && m ? { title: m[1], year: Number(m[2]) } : { title: raw, year: null as number | null };
  });
  const results = await Promise.all(
    wanted.map(({ title }) =>
      fetch(`https://api.themoviedb.org/3/search/multi?api_key=${key}&query=${encodeURIComponent(title)}&include_adult=false`, {
        next: { revalidate: 86400 },
      })
        .then((r) => (r.ok ? r.json() : null))
        .catch(() => null)
    )
  );
  const out: TmdbMatch[] = [];
  const seen = new Set<number>();
  results.forEach((data, i) => {
    const list: any[] = (data?.results || []).filter((r: any) => r.media_type === "tv" || r.media_type === "movie");
    let top = data?.results?.[0];
    if (strict) {
      const { title, year } = wanted[i];
      top = list.slice(0, 8).find((r) => {
        const sameName = [r.title, r.name, r.original_title, r.original_name].some((n) => n && norm(n) === norm(title));
        const y = Number(String(r.release_date || r.first_air_date || "").slice(0, 4));
        return sameName && (!year || !y || Math.abs(y - year) <= 1) && (r.vote_count ?? 0) >= 20;
      });
    }
    if (!top || (top.media_type !== "tv" && top.media_type !== "movie") || seen.has(top.id)) return;
    seen.add(top.id);
    out.push({
      id: top.id,
      media_type: top.media_type,
      title: top.title || top.name || "Untitled",
      backdrop_path: top.backdrop_path || top.poster_path || null,
      overview: top.overview || "",
      release_date: top.release_date || top.first_air_date || "",
    });
  });
  return out;
}
