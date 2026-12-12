import { NextRequest, NextResponse } from "next/server";
import { getAdmin } from "@/lib/admin";

export const dynamic = "force-dynamic";
export const maxDuration = 30;

// Admin console data. Only users listed in app_admins get anything back.
export async function GET(request: NextRequest) {
  const ctx = await getAdmin(request);
  if (!ctx) return NextResponse.json({ error: "Not found" }, { status: 404 });

  const days = Math.max(1, Math.min(Number(request.nextUrl.searchParams.get("days")) || 30, 365));
  const { data, error } = await ctx.admin.rpc("admin_stats", { p_days: days });
  if (error) {
    console.error("admin_stats failed", error);
    return NextResponse.json({ error: error.message }, { status: 500 });
  }
  // Trivia Party (table from 20261212000000_trivia_party.sql; zeros if it is not there yet)
  const since = new Date(Date.now() - days * 86_400_000).toISOString();
  const { data: games } = await ctx.admin.from("trivia_games").select("players").gte("created_at", since).limit(10000);
  const features = { ...(data?.features ?? {}), trivia_games: games?.length ?? 0, trivia_players: (games ?? []).reduce((n: number, g: { players: number }) => n + g.players, 0) };
  return NextResponse.json({ ...data, features }, { headers: { "Cache-Control": "no-store" } });
}
