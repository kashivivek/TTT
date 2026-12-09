import { NextRequest } from "next/server";
import { getAdminClient } from "@/lib/server-auth";
import { verify } from "@/lib/social/sign";
import { publishPost } from "@/lib/social/post";

export const dynamic = "force-dynamic";
export const maxDuration = 60;

const ACTION: string = "approve";
const html = (body: string, status = 200) =>
  new Response(`<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><body style="font-family:system-ui;background:#141414;color:#fff;padding:32px;max-width:520px;margin:auto">${body}</body>`, {
    status,
    headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "x-robots-tag": "noindex" },
  });

async function authorised(id: string | null, t: string | null) {
  return !!id && /^[0-9a-f-]{36}$/.test(id) && (await verify(`${ACTION}:${id}`, t));
}

// GET only shows a confirm button: email scanners prefetch links, so GET must not change anything.
export async function GET(request: NextRequest) {
  const q = request.nextUrl.searchParams;
  if (!(await authorised(q.get("id"), q.get("t")))) return html("<h2>Invalid or expired link</h2>", 403);
  return html(`<h2>${ACTION === "approve" ? "Post to Instagram and Facebook?" : "Skip this post?"}</h2>
    <form method="post"><input type="hidden" name="id" value="${q.get("id")}"><input type="hidden" name="t" value="${q.get("t")}">
    <button style="background:#FFD200;border:0;padding:14px 28px;border-radius:10px;font-size:18px;font-weight:700">Confirm</button></form>`);
}

export async function POST(request: NextRequest) {
  const form = await request.formData();
  const id = String(form.get("id") || "");
  if (!(await authorised(id, String(form.get("t") || "")))) return html("<h2>Invalid or expired link</h2>", 403);
  const admin = getAdminClient();
  if (!admin) return html("<h2>Server not configured</h2>", 500);
  const row = await publishPost(admin, id);
  if (!row) return html("<h2>Already handled</h2><p>This post was already approved, skipped or published.</p>");
  const lines = Object.entries(row.results).map(([k, v]) => `<li>${k}: ${v.error ? "failed - " + v.error.replace(/</g, "&lt;") : `<a style="color:#FFD200" href="${v.url || "#"}">posted</a>`}</li>`);
  return html(`<h2>${row.status === "published" ? "Posted" : "Failed"}</h2><ul>${lines.join("")}</ul>`);
}
