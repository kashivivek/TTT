import { createElement } from "react";
import { ImageResponse } from "next/og";
import RadarSlide from "@/components/social/RadarSlide";
import { decodeJson, verify } from "@/lib/social/sign";
import type { RadarPayload } from "@/lib/social/types";

export const runtime = "edge";

// Public, but only renders payloads signed by our own cron (SOCIAL_APPROVE_SECRET).
// GET /api/og/social/radar?d=<base64url RadarPayload>&s=<slide>&sig=<hmac of d>
export async function GET(request: Request) {
  const q = new URL(request.url).searchParams;
  const d = q.get("d") || "";
  if (!d || !(await verify(d, q.get("sig")))) return new Response("Forbidden", { status: 403 });

  let p: RadarPayload;
  try {
    p = decodeJson<RadarPayload>(d);
  } catch {
    return new Response("Bad request", { status: 400 });
  }
  const slide = Math.max(0, Math.min(Number(q.get("s") || 0) || 0, p.titles.length + 1));
  const siteUrl = process.env.NEXT_PUBLIC_SITE_URL || "https://tvtime.online";
  // .ts (not .tsx) on purpose: the static app bundle only excludes .ts routes (see next.config.mjs).
  return new ImageResponse(createElement(RadarSlide, { p, slide, siteUrl }), { width: 1080, height: 1350 });
}
