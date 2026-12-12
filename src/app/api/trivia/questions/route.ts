import { NextRequest, NextResponse } from "next/server";
import { buildQuestions } from "@/lib/trivia/build";
import { MAX_PROMPT, PACKS, type PackId } from "@/lib/trivia/types";
import { rateLimit } from "@/lib/rate-limit";
import { getAdminClient, getUserFromRequest } from "@/lib/server-auth";
import { askGroqForTitles, resolveTitles } from "@/lib/groq";

export const dynamic = "force-dynamic";
export const maxDuration = 30;

const ipOf = (request: NextRequest) => request.headers.get("x-forwarded-for")?.split(",")[0]?.trim() || "local";
const clampCount = (n: unknown) => Math.max(3, Math.min(Number(n) || 10, 20));

async function blockedIds(): Promise<Set<number>> {
  // Same takedown list as the social posts.
  const { data } = (await getAdminClient()?.from("social_blocklist").select("tmdb_id")) ?? { data: null };
  return new Set<number>((data ?? []).map((r: { tmdb_id: number }) => r.tmdb_id));
}

async function respond(pack: PackId, count: number, ids: string[], extra: Record<string, unknown> = {}) {
  const questions = await buildQuestions(pack, count, ids, await blockedIds());
  if (questions.length < 3) {
    return NextResponse.json(
      { error: pack === "custom" ? "Not enough well-known titles for that idea. Try something broader." : "Not enough data for this pack yet" },
      { status: 422 }
    );
  }
  return NextResponse.json({ pack, questions, ...extra }, { headers: { "Cache-Control": "no-store" } });
}

// GET /api/trivia/questions?pack=trending&count=10[&ids=tv:1399,movie:603]
// Returns questions with answers: only the host screen calls this and keeps the answers to itself.
export async function GET(request: NextRequest) {
  if (!rateLimit(`trivia:${ipOf(request)}`, 20, 60_000)) return NextResponse.json({ error: "Too many requests" }, { status: 429 });
  const q = request.nextUrl.searchParams;
  const pack = (PACKS.find((p) => p.id === q.get("pack") && p.id !== "custom")?.id || "trending") as PackId;
  const ids = (q.get("ids") || "").split(",").filter(Boolean).slice(0, 60);
  try {
    return await respond(pack, clampCount(q.get("count")), ids);
  } catch (e) {
    console.error("trivia questions failed", e);
    return NextResponse.json({ error: "Could not build questions" }, { status: 500 });
  }
}

// POST { prompt, count }: custom quiz. The AI picks titles that fit the idea; every question and answer comes from TMDB.
export async function POST(request: NextRequest) {
  const user = await getUserFromRequest(request);
  if (!user) return NextResponse.json({ error: "Sign in to create your own quiz" }, { status: 401 });
  if (!rateLimit(`trivia-ai:${user.id}`, 15, 60 * 60 * 1000)) {
    return NextResponse.json({ error: "You've made a lot of quizzes. Try again in a bit." }, { status: 429 });
  }
  const body = await request.json().catch(() => null);
  const idea = typeof body?.prompt === "string" ? body.prompt.replace(/\s+/g, " ").trim().slice(0, MAX_PROMPT) : "";
  if (idea.length < 2) return NextResponse.json({ error: "Type an idea for your quiz" }, { status: 400 });

  try {
    const ai = await askGroqForTitles(`You are picking titles for a movie and TV trivia game.

Quiz theme from the host: "${idea.replace(/"/g, "'")}"

Return up to 16 movies or TV shows that truly fit the theme. Rules:
- Every title must match the theme exactly (right actor, director, decade, genre or country). If you are not sure a title fits, leave it out.
- Prefer popular, well-known titles most players will recognise.
- Use the exact official title followed by the release year, like "Inception (2010)".
- If the theme is not about movies or TV, pick popular movies or shows closely connected to it.

Return ONLY a JSON array of strings, no explanations, no markdown.`);
    if ("error" in ai) return NextResponse.json({ error: ai.status === 429 ? ai.error : "The AI couldn't make that quiz. Try again." }, { status: ai.status });

    const matches = await resolveTitles(ai.titles, 16, true);
    const ids = matches.map((m) => `${m.media_type}:${m.id}`);
    if (ids.length < 4) return NextResponse.json({ error: "Not enough well-known titles for that idea. Try something broader." }, { status: 422 });
    return await respond("custom", clampCount(body?.count), ids, { title: idea });
  } catch (e) {
    console.error("trivia custom quiz failed", e);
    return NextResponse.json({ error: "Could not build the quiz" }, { status: 500 });
  }
}
