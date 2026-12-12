import { NextRequest, NextResponse } from "next/server";
import { buildQuestions } from "@/lib/trivia/build";
import { PACKS, type PackId } from "@/lib/trivia/types";
import { rateLimit } from "@/lib/rate-limit";
import { getAdminClient } from "@/lib/server-auth";

export const dynamic = "force-dynamic";
export const maxDuration = 30;

// GET /api/trivia/questions?pack=trending&count=10[&ids=tv:1399,movie:603]
// Returns questions with answers: only the host screen calls this and keeps the answers to itself.
export async function GET(request: NextRequest) {
  const ip = request.headers.get("x-forwarded-for")?.split(",")[0]?.trim() || "local";
  if (!rateLimit(`trivia:${ip}`, 20, 60_000)) return NextResponse.json({ error: "Too many requests" }, { status: 429 });

  const q = request.nextUrl.searchParams;
  const pack = (PACKS.find((p) => p.id === q.get("pack"))?.id || "trending") as PackId;
  const count = Math.max(3, Math.min(Number(q.get("count")) || 10, 20));
  const ids = (q.get("ids") || "").split(",").filter(Boolean).slice(0, 60);

  try {
    // Same takedown list as the social posts.
    const { data } = (await getAdminClient()?.from("social_blocklist").select("tmdb_id")) ?? { data: null };
    const blocked = new Set<number>((data ?? []).map((r: { tmdb_id: number }) => r.tmdb_id));
    const questions = await buildQuestions(pack, count, ids, blocked);
    if (questions.length < 3) return NextResponse.json({ error: "Not enough data for this pack yet" }, { status: 422 });
    return NextResponse.json({ pack, questions }, { headers: { "Cache-Control": "no-store" } });
  } catch (e) {
    console.error("trivia questions failed", e);
    return NextResponse.json({ error: "Could not build questions" }, { status: 500 });
  }
}
