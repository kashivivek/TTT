import { NextResponse } from "next/server";
import { getAdmin } from "@/lib/admin";

export const dynamic = "force-dynamic";

// Lets the app decide whether to show the Admin console link. Never errors: non-admins just get false.
export async function GET(request: Request) {
  const ok = await getAdmin(request).catch(() => null);
  return NextResponse.json({ admin: !!ok }, { headers: { "Cache-Control": "no-store" } });
}
