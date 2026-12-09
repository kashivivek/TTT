import { NextRequest, NextResponse } from "next/server";
import { escapeHtml, getAdminClient } from "@/lib/server-auth";
import { SITE_URL } from "@/lib/site";
import { buildRadar, formatForDate } from "@/lib/social/radar";
import { writeCaption } from "@/lib/social/caption";
import { actionToken, publishPost, slideUrls } from "@/lib/social/post";
import type { RadarFormat, SocialPostRow } from "@/lib/social/types";

export const dynamic = "force-dynamic";
export const maxDuration = 60;

const FORMATS: RadarFormat[] = ["out-this-week", "coming-next-week", "just-dropped", "trending-now"];

async function sendAdmin(subject: string, html: string) {
  const key = process.env.RESEND_API_KEY;
  if (!key) return;
  await fetch("https://api.resend.com/emails", {
    method: "POST",
    headers: { Authorization: `Bearer ${key}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      from: process.env.RESEND_FROM || "TTT <onboarding@resend.dev>",
      to: process.env.ADMIN_EMAIL || "kashivivek@gmail.com",
      subject,
      html,
    }),
  }).catch((e) => console.error("social email failed", e));
}

/** Auto mode: tell the owner what happened (posted, partly failed, failed or skipped). */
async function emailOutcome(region: string, format: string, outcome: { row?: SocialPostRow | null; note?: string; images?: string[] }) {
  const { row, note, images } = outcome;
  if (!row) {
    await sendAdmin(`[TTT social] NOT POSTED: ${format} (${region})`, `<p>${escapeHtml(note || "Unknown problem")}</p>`);
    return;
  }
  const entries = Object.entries(row.results);
  const failed = entries.filter(([, v]) => v.error);
  const status = row.status === "published" ? (failed.length ? "PARTLY POSTED" : "POSTED") : "FAILED";
  const lines = entries.length
    ? entries.map(([k, v]) => `<li><b>${escapeHtml(k)}</b>: ${v.error ? "FAILED - " + escapeHtml(v.error) : `posted ${v.url ? `<a href="${escapeHtml(v.url)}">${escapeHtml(v.url)}</a>` : ""}`}</li>`).join("")
    : "<li>No platform is configured (check IG_* / FB_* env vars).</li>";
  await sendAdmin(
    `[TTT social] ${status}: ${format} (${region})`,
    `<h3>${status}</h3><ul>${lines}</ul>
     <pre style="white-space:pre-wrap;font-family:inherit">${escapeHtml(row.caption)}</pre>
     ${(images || []).slice(0, 2).map((u) => `<img src="${u}" width="260" style="margin:4px;border-radius:8px"/>`).join("")}`
  );
}

async function emailPreview(row: SocialPostRow, images: string[]) {
  const key = process.env.RESEND_API_KEY;
  if (!key) return;
  const approve = `${SITE_URL}/api/social/approve?id=${row.id}&t=${await actionToken(row.id, "approve")}`;
  const skip = `${SITE_URL}/api/social/skip?id=${row.id}&t=${await actionToken(row.id, "skip")}`;
  await fetch("https://api.resend.com/emails", {
    method: "POST",
    headers: { Authorization: `Bearer ${key}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      from: process.env.RESEND_FROM || "TTT <onboarding@resend.dev>",
      to: process.env.ADMIN_EMAIL || "kashivivek@gmail.com",
      subject: `[TTT social] ${row.format} (${row.region}) ${row.post_date}`,
      html: `
        <p><a href="${approve}" style="background:#FFD200;color:#111;padding:10px 18px;border-radius:8px;text-decoration:none;font-weight:bold">Approve and post</a>
        &nbsp; <a href="${skip}">Skip</a></p>
        <pre style="white-space:pre-wrap;font-family:inherit">${escapeHtml(row.caption)}\n\n${escapeHtml(row.hashtags.join(" "))}</pre>
        ${images.slice(0, 3).map((u) => `<img src="${u}" width="320" style="margin:4px;border-radius:8px"/>`).join("")}
        <p style="color:#888;font-size:12px">${images.length} slides. Mode: ${escapeHtml(process.env.SOCIAL_MODE || "approval")}</p>`,
    }),
  }).catch((e) => console.error("social preview email failed", e));
}

/**
 * Triggered per region by .github/workflows/social-post.yml (?region=IN / ?region=US).
 * Mon = Out This Week, Thu = Coming Next Week, Fri = Just Dropped, Sun = Trending Now.
 * Creates one draft per region (SOCIAL_REGIONS, default US,IN) and emails a preview with Approve/Skip links.
 * SOCIAL_MODE=auto publishes immediately instead.
 * Test params (still need the bearer secret): ?dry=1 (no save), ?format=<format> (any day), ?region=IN.
 */
export async function GET(request: NextRequest) {
  const secret = process.env.CRON_SECRET;
  if (!secret || request.headers.get("authorization") !== `Bearer ${secret}`) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!process.env.SOCIAL_APPROVE_SECRET) return NextResponse.json({ error: "SOCIAL_APPROVE_SECRET not set" }, { status: 500 });
  const admin = getAdminClient();
  if (!admin) return NextResponse.json({ error: "Service role not configured" }, { status: 500 });

  const q = request.nextUrl.searchParams;
  const dry = q.get("dry") === "1";
  const today = new Date().toISOString().slice(0, 10); // UTC
  const forced = q.get("format") as RadarFormat | null;
  const format = forced && FORMATS.includes(forced) ? forced : formatForDate(today);
  if (!format) return NextResponse.json({ skipped: "no radar format today", today });

  const regions = (q.get("region") || process.env.SOCIAL_REGIONS || "US,IN")
    .split(",")
    .map((r) => r.trim().toUpperCase())
    .filter((r) => /^[A-Z]{2}$/.test(r));

  const { data: blockedRows } = await admin.from("social_blocklist").select("tmdb_id");
  const blocked = new Set<number>((blockedRows ?? []).map((r: { tmdb_id: number }) => r.tmdb_id));
  const auto = process.env.SOCIAL_MODE === "auto";
  const out: unknown[] = [];

  for (const region of regions) {
    try {
      if (!dry) {
        const { data: existing } = await admin.from("social_posts").select("*").eq("post_date", today).eq("region", region).maybeSingle();
        if (existing) {
          // Auto mode: retry a failed post, or one stuck in "approved" (function was cut off mid-publish). Platforms that already posted are skipped.
          const stuck = existing.status === "approved" && Date.now() - Date.parse(existing.created_at) > 5 * 60_000;
          if (auto && (existing.status === "failed" || stuck)) {
            if (stuck) await admin.from("social_posts").update({ status: "failed" }).eq("id", existing.id).eq("status", "approved");
            const done = await publishPost(admin, existing.id);
            out.push({ region, retried: true, status: done?.status, results: done?.results });
            await emailOutcome(region, existing.format, { row: done, images: await slideUrls(existing.payload) });
          } else {
            out.push({ region, skipped: `already exists (${existing.status})` });
          }
          continue;
        }
      }
      const payload = await buildRadar(format, region, today, blocked);
      if (!payload) {
        out.push({ region, skipped: "not enough titles" });
        if (auto && !dry) await emailOutcome(region, format, { note: "Skipped: TMDB had too few qualifying titles for this format and region today." });
        continue;
      }
      const { caption, hashtags } = await writeCaption(payload);
      const images = await slideUrls(payload);
      if (dry) { out.push({ region, payload, caption, hashtags, images }); continue; }

      const { data: row, error } = await admin
        .from("social_posts")
        .insert({ post_date: today, region, format, payload, caption, hashtags })
        .select("*")
        .single();
      if (error || !row) {
        out.push({ region, error: error?.message });
        if (auto) await emailOutcome(region, format, { note: `Could not save the draft: ${error?.message || "unknown"} (is the social_posts migration applied?)` });
        continue;
      }

      if (auto) {
        const done = await publishPost(admin, row.id);
        out.push({ region, status: done?.status, results: done?.results });
        await emailOutcome(region, format, { row: done, images });
      } else {
        await emailPreview(row as SocialPostRow, images);
        out.push({ region, status: "draft", id: row.id });
      }
    } catch (e) {
      console.error("social-post failed", region, e);
      const msg = e instanceof Error ? e.message : String(e);
      out.push({ region, error: msg });
      if (auto && !dry) await emailOutcome(region, format, { note: `Job crashed: ${msg}` });
    }
  }
  return NextResponse.json({ format, today, results: out });
}
