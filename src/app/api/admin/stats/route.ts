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
  return NextResponse.json(data, { headers: { "Cache-Control": "no-store" } });
}
