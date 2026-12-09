import type { SupabaseClient } from "@supabase/supabase-js";
import { SITE_URL, PLAY_STORE_URL } from "@/lib/site";
import { encodeJson, sign } from "./sign";
import type { RadarPayload, SocialPostRow } from "./types";
import { instagram } from "./publish/instagram";
import { facebook } from "./publish/facebook";
import type { Publisher } from "./publish/graph";

/** Public, signed image URLs for every slide of a post (cover, one per title, CTA). */
export async function slideUrls(p: RadarPayload): Promise<string[]> {
  const d = encodeJson(p);
  const sig = await sign(d);
  return Array.from({ length: p.titles.length + 2 }, (_, s) => `${SITE_URL}/api/og/social/radar?d=${d}&s=${s}&sig=${sig}`);
}

export function fullCaption(row: Pick<SocialPostRow, "caption" | "hashtags">, platform: "instagram" | "facebook"): string {
  if (platform === "facebook") return `${row.caption}\n\nGet it on Google Play: ${PLAY_STORE_URL}\n\n${row.hashtags.join(" ")}`;
  return `${row.caption}\n\n${row.hashtags.join(" ")}`;
}

/**
 * Publishes an approved post to every configured platform. One platform failing never blocks the other.
 * Claims the row first (draft or failed -> approved) so a double click or retry can't post twice.
 */
export async function publishPost(admin: SupabaseClient, id: string): Promise<SocialPostRow | null> {
  const { data: claimed } = await admin
    .from("social_posts")
    .update({ status: "approved" })
    .eq("id", id)
    .in("status", ["draft", "failed"])
    .select("*")
    .maybeSingle();
  if (!claimed) return null;

  const row = claimed as SocialPostRow;
  const images = await slideUrls(row.payload);
  const platforms: Publisher[] = [instagram, facebook].filter((p) => p.enabled());
  // Keep earlier successes so a retry never posts twice to the same platform.
  const results: SocialPostRow["results"] = { ...(row.results || {}) };

  // Platforms run in parallel (Vercel's 60s limit). Each success is saved at once in case the function is cut off.
  await Promise.all(
    platforms.map(async (platform) => {
      if (results[platform.id]?.id) return;
      try {
        const r = await platform.publish({ caption: fullCaption(row, platform.id), imageUrls: images });
        results[platform.id] = { id: r.id, url: r.url };
      } catch (e) {
        results[platform.id] = { error: e instanceof Error ? e.message : String(e) };
      }
      await admin.from("social_posts").update({ results }).eq("id", id);
    })
  );

  const anyOk = Object.values(results).some((r) => r.id);
  const { data } = await admin
    .from("social_posts")
    .update({ status: anyOk ? "published" : "failed", results, published_at: anyOk ? new Date().toISOString() : null })
    .eq("id", id)
    .select("*")
    .single();
  return data as SocialPostRow;
}

/** One-click link: signed with the post id + action. */
export async function actionToken(id: string, action: "approve" | "skip") {
  return sign(`${action}:${id}`);
}
