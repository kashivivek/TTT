# Social auto-post plan (Instagram + Facebook first)

Goal: publish **one post a day** to **Instagram and Facebook (Page)**, generated automatically from TMDB data, aggregated TTT user data and Groq. Each post links back to https://tvtime.online, so it brings in followers and installs.

**Scope decision (Dec 2026, owner):** Instagram + Facebook only. Threads, Bluesky, X and TikTok are deferred (kept in section 3 as "Later"). Posts use **real posters** because people click on real titles. The main strategy is the **Release Radar** (section 4.0): what is releasing this week, with the call to action *"Download TTT and track it"*.

Roadmap item: **R18** in [ROADMAP.md](../ROADMAP.md).

> **Status (Dec 2026): Phase 1 built (Release Radar F18-F20, Instagram + Facebook, approval mode, regions US + IN). Not deployed. Remaining: Phase 0 owner setup, then Phase 2 formats.**
> Known data limit: TMDB has no streaming-provider data before a title is released, so unreleased shows are labelled by network (e.g. Netflix) and movies as "In theaters" or "Digital release".
>
> Written for a coding agent (Claude Code / Copilot) to pick up. Read the README first ("Tech stack", "Database", "Background job", "Gotchas").
> Items marked **(verify)** are platform details that change often. Check the official docs before building on them.

---

## 1. Ground rules (do not skip)

1. **Brand = "TTT" only.** Never write "TV Time" in captions, images, handles or bios. Google Play already rejected the app for impersonating TV Time, and social platforms enforce the same policy.
2. **Real posters and backdrops are allowed (owner decision).** Source them only from TMDB (`image.tmdb.org`), never scraped from elsewhere. Rules to limit the risk:
   - Put the TTT frame, title text and "Data: TMDB" credit on every image; never crop out studio/network logos baked into the art.
   - Do not use streaming-service logos as if TTT were affiliated; write "on Netflix" as plain text. No implied endorsement.
   - Keep the typographic designs (`#141414` background, `#FFD200` yellow, `store-assets/templates/screens.html`) as the frame and as the fallback when a poster is missing.
   - Takedown rule: if a rights holder or platform complains, delete that post the same day (add `social_posts.status='removed'`) and add the title to a `social_blocklist`. Keep a log.
   - Risk accepted by the owner: Instagram/Facebook can still remove posts or strike the account for copyright. TMDB's terms are written for in-app use, so confirm promotional use with TMDB (ties to roadmap C3).
3. **User data = aggregates only.** Only publish a stat when **≥ 20 distinct users** contributed to it. Never show names, display names, comments or anything traceable to one person.
4. **Approval mode first.** For the first 2–3 weeks the cron only creates **drafts** and emails a preview. Nothing is published until it's approved. Afterwards switch to `SOCIAL_MODE=auto`, which publishes unless vetoed.
5. **Never automate Reddit.** Post there by hand.
7. **Every post has the same CTA:** *"Track it free. Download TTT (link in bio)."* iOS is not shipped yet, so the link is the Google Play page (plus the web app); say "Android" until R14 ships.
6. **Secrets** go only in Vercel env vars (see README "Gotchas"). Never commit tokens.

---

## 2. Architecture

```
Vercel Cron  "0 16 * * *"  (16:00 UTC ≈ 8am PT / 11am ET / 9:30pm IST)
  └─ GET /api/cron/social-post            (Bearer CRON_SECRET, same check as /api/cron/new-episodes)
       1. pickFormat(today)               → weekly calendar + event overrides (premiere/finale)
       2. format.build()                  → { slides: SlideData[], facts } from TMDB + Supabase aggregates
       3. writeCaption(facts)             → Groq: 5 hooks → pick best, caption, hashtags, CTA
       4. insert social_posts row         → status 'draft' (or 'approved' in auto mode)
       5. if approved → publish to Instagram, then Facebook Page, store remote ids / errors
       6. email ADMIN_EMAIL preview (Resend) with Approve / Skip links

GET  /api/og/social/[format]?id=<post_id>&slide=<n>   → next/og ImageResponse 1080×1350 (4:5)
GET  /api/social/approve?id=…&token=…               → approve + publish now
GET  /api/social/skip?id=…&token=…                  → mark skipped
```

Images must be **public URLs** because Instagram/Threads fetch them. The `/api/og/social/...` route is public, the same as `/api/og/recap`.

### Files to create

| Path | Purpose |
|---|---|
| `supabase/migrations/2026120X000000_social_posts.sql` | `social_posts` table + aggregate SQL functions |
| `src/app/api/cron/social-post/route.ts` | daily job (copy auth + `maxDuration` pattern from `api/cron/new-episodes/route.ts`) |
| `src/app/api/og/social/[format]/route.ts` | image renderer (`ImageResponse`, edge runtime, like `api/og/recap/route.ts`) |
| `src/components/social/*.tsx` | one React component per slide layout (Receipt, Chart, List, EmojiGuess, ThisOrThat, BigNumber) |
| `src/lib/social/formats.ts` | format registry: `{ id, day, build(), slides, captionPrompt }` |
| `src/lib/social/calendar.ts` | `pickFormat(date)` + event overrides |
| `src/lib/social/caption.ts` | Groq caption writer (reuse `GROQ_API_KEY` / `GROQ_MODEL` / `GROQ_API_URL` handling from `api/groq-suggestions/route.ts`) |
| `src/lib/social/publish/instagram.ts`, `facebook.ts` | one publisher per platform, same interface (add `threads.ts`, `bluesky.ts`, `x.ts` later) |
| `src/app/api/social/approve/route.ts`, `skip/route.ts` | approval links (HMAC token from `SOCIAL_APPROVE_SECRET`) |
| `vercel.json` | add the second cron entry |

### Publisher interface

```ts
interface Publisher {
  id: "instagram" | "facebook";              // later: "threads" | "bluesky" | "x"
  enabled(): boolean;                         // env vars present
  publish(post: {
    caption: string;
    imageUrls: string[];                      // 1 = single image, >1 = carousel
    link: string;                             // UTM-tagged tvtime.online URL
  }): Promise<{ remoteId: string; url?: string }>;
}
```

Run publishers independently. One platform failing must not block the others. Store each result per platform.

### Database

```sql
create table public.social_posts (
  id            uuid primary key default gen_random_uuid(),
  post_date     date not null unique,              -- one post per day
  format        text not null,
  payload       jsonb not null,                    -- slide data + facts used for the caption
  caption       text not null,
  hashtags      text[] not null default '{}',
  status        text not null default 'draft'      -- draft | approved | published | skipped | failed
                check (status in ('draft','approved','published','skipped','failed')),
  results       jsonb not null default '{}',       -- { instagram: { id, url, error }, threads: {...} }
  answer_for    uuid references public.social_posts(id), -- emoji-guess reveal links to the question post
  created_at    timestamptz not null default now(),
  published_at  timestamptz
);
alter table public.social_posts enable row level security;  -- no policies: service role only
```

Aggregate functions are `security definer` and callable only by the service role. Each one enforces the ≥ 20 users threshold:

- `social_abandonment_index(limit int)`: shows with the highest share of `tracked_shows` rows that have `media_type='tv'` and `updated_at < now() - interval '14 days'`, grouped by `tmdb_id`, plus the most common `current_season/current_episode` where people stopped. Schema details are in README "How progress tracking works".
- `social_weekly_leaderboard(limit int)`: `watch_history` episode counts in the last 7 days, grouped by `tmdb_id`, where `count(distinct user_id) >= 20`.
- `social_comebacks(limit int)`: shows with watch activity this week after ≥ 30 days of inactivity for the same users.

Until the user base is large enough, these formats fall back to TMDB-only formats automatically (`build()` returns `null` → calendar picks the fallback).

### Env vars (Vercel)

| Name | Notes |
|---|---|
| `SOCIAL_MODE` | `approval` (default) or `auto` |
| `SOCIAL_APPROVE_SECRET` | `openssl rand -hex 32`, used to sign approve/skip links |
| `IG_USER_ID`, `IG_ACCESS_TOKEN` | Instagram Business/Creator account id + long-lived token **(verify token type / expiry)** |
| `FB_PAGE_ID`, `FB_PAGE_ACCESS_TOKEN` | Facebook Page that is linked to the Instagram account; long-lived Page token with `pages_manage_posts` **(verify)** |
| `SOCIAL_REGION` | TMDB watch region for "what's releasing" (default `US`; add `IN` etc. later) |
| *(later)* `THREADS_*`, `BLUESKY_*`, `X_*` | deferred platforms |

Existing vars reused: `CRON_SECRET`, `SUPABASE_SERVICE_ROLE_KEY`, `TMDB_*`, `GROQ_*`, `RESEND_*`, `ADMIN_EMAIL`, `NEXT_PUBLIC_SITE_URL`.

---

## 3. Platform notes

**Now: Instagram + Facebook. Everything else below the Facebook row is Later.**

| Platform | Flow | Setup (owner does this, needs personal login) |
|---|---|---|
| **Instagram** | Single image: `POST /{ig-user-id}/media` (`image_url`, `caption`) → `POST /{ig-user-id}/media_publish` (`creation_id`). Carousel: create each child with `is_carousel_item=true`, then a `CAROUSEL` container with `children`, then publish. Poll container `status_code` until `FINISHED` before publishing. Daily publish cap ~100/24h **(verify)**. | 1. Create IG account `@ttt.tracker` (or similar, no "tvtime"). 2. Switch to Professional (Creator/Business). 3. Create a Meta developer app (Business type). 4. Either "Instagram API with Instagram Login" or link a Facebook Page + "Instagram Graph API" **(verify which Meta currently recommends)**. 5. Permissions: `instagram_business_basic`, `instagram_business_content_publish` (or legacy `instagram_basic`, `instagram_content_publish`). 6. Generate a long-lived token; note the refresh/expiry rules. |
| **Facebook Page** | `POST /{page-id}/photos` (`url`, `message`) for one image; for a multi-image post upload each with `published=false`, then `POST /{page-id}/feed` with `attached_media`. Link goes in `message` (previews are not guaranteed). | Create a Facebook Page named TTT, link it to the Instagram account (same Meta app, same Business). Add `pages_manage_posts`, `pages_read_engagement` **(verify; may need app review)**. |
| *Later:* **Threads** | `POST /{threads-user-id}/threads` (`media_type=IMAGE|TEXT|CAROUSEL`, `image_url`, `text`) → `POST /{threads-user-id}/threads_publish`. | Add the Threads use case to the same Meta app; permissions `threads_basic`, `threads_content_publish`. |
| *Later:* **Bluesky** | `@atproto/api`: `agent.login()` → `uploadBlob(image)` → `agent.post({ text, embed: images, facets })`. 300-char limit. | Create account, app password. Easiest one. Do it first to test the pipeline. |
| *Later:* **X** | v2 `POST /2/tweets` + media upload. | Optional; check pricing and limits first. |
| *Later:* **TikTok** | Content Posting API needs an app audit before public posting. | Phase 3+, only if Reels work. |

Token refresh: add a small weekly cron, or a check inside the daily job, that refreshes long-lived Meta tokens before they expire. It should email `ADMIN_EMAIL` if refresh fails.

---

## 4. Content formats

Every format gives Groq a **facts object**, and the caption must only use those facts (no made-up numbers). Captions end with a CTA: *"Track yours free → tvtime.online"* (link in bio on IG). Use UTM links: `?utm_source=<platform>&utm_medium=social&utm_campaign=<format>`.

### 4.0 Core strategy: Release Radar (main content, 3-4 posts a week)

Real posters, one clear message: **"This is releasing. Track it in TTT."** Data is TMDB, filtered to the configured `SOCIAL_REGION`, popular titles only (`popularity` / `vote_count` thresholds so we don't post obscure releases).

| ID | Format | Data | Slides |
|---|---|---|---|
| F18 | **Out This Week** (Mon): new movies and shows releasing Mon-Sun, grouped by service ("New on Netflix this week") | TMDB `discover/movie` with `watch_region`, `with_watch_providers` (Netflix 8, Prime 9, Disney+ 337, Max 1899 **(verify ids)**), `primary_release_date` / `air_date` in the week; `/tv/on_the_air`; TV season premieres from `next_episode_to_air` | Cover (week range + top poster), 1 slide per title (poster, title, service, date, "Track it in TTT" chip), CTA slide with the Play badge |
| F19 | **Just Dropped** (Fri/Sat): "Released last week, did you watch it?" The biggest title that landed on a streaming service in the last 7 days | same queries, past window, ranked by popularity | 1 hero poster slide with "Watched it? Rate it in TTT" + 2-3 runners-up |
| F20 | **Coming Next Week** (Thu): countdown teaser for the next week's top 3-5 | same, next window | Poster carousel with release dates, "Set a reminder in TTT" (TTT sends episode alerts) |
| F22 | **Trending Now** (Sun, built): top 5 weekly trending movies or shows (alternating weeks), ranked posters; in India only titles available there | TMDB `/trending/{movie,tv}/week` + watch providers | Cover, 1 slide per title with rank, CTA |
| F21 | **Season Finale / Premiere Alert** (event override) | `next_episode_to_air` and `last_episode_to_air` of tracked-popular shows | Single poster + date |

Captions: lead with the title the audience knows ("**<Hit show>** is back on Friday"), list the rest, then CTA. Add 5-8 hashtags (`#netflix`, `#newonnetflix`, show names). Facebook gets the same images with a longer caption and the link in the text.

Rules: only include a title if TMDB has a poster, release date and a watch provider for the region; skip rumours/unconfirmed dates; never claim "streaming on X" unless the provider data says so.

### A. Unique to TTT (needs aggregates, ≥ 20 users)

| ID | Format | Data | Slides |
|---|---|---|---|
| F1 | **The Abandonment Index**: "Shows people quit — and the exact episode they gave up" | `social_abandonment_index` | Title slide + 1 per show (big episode code "S01E04", % who stopped) + CTA |
| F2 | **Weekly Binge Leaderboard** | `social_weekly_leaderboard` | Top-10 list, rank numbers in yellow |
| F3 | **The Comeback Board**: shows people returned to | `social_comebacks` | List |

### B. Data graphics (TMDB only, always available)

| ID | Format | Data | Slides |
|---|---|---|---|
| F4 | **The Decline Chart**: episode rating by season for a famous show | TMDB `/tv/{id}/season/{n}` episode `vote_average` | Line/bar chart, one slide. Pick from a curated list of long-running shows. |
| F5 | **Life Cost Receipt** | TMDB `episode_run_time` × episode count | Receipt layout: show, episodes, total hours, "≈ N days of your life", "TOTAL: worth it?" |
| F6 | **Binge Math**: "Start today at 2h/day and you finish on <date>" | same as F5 | Big-number slide |
| F7 | **Cancelled on a Cliffhanger** | TMDB `status = Canceled`, curated list | Memorial "RIP" style card |
| F8 | **Hidden Gem Friday** | TMDB discover: `vote_average ≥ 8`, `vote_count` 200–2000 | 3-slide carousel |

### C. Engagement (drives comments → reach)

| ID | Format | Notes |
|---|---|---|
| F9 | **Guess the Show from 3 Emojis** | Groq picks a popular show and writes 3 emojis. Store the answer in `payload`. The reveal goes out next day (Sunday post or a Threads reply) via `answer_for`. |
| F10 | **This or That** | Two shows side by side, "Comment A or B". |
| F11 | **Hot Take Tuesday** | Groq writes a spicy but harmless opinion. Guardrails: no real people's personal lives, no politics, religion or slurs. A blocklist check runs before saving. |
| F12 | **Rate the Finale (1–10)** | Event override: the day after a TMDB `last_episode_to_air` that is a season/series finale for a popular show. |
| F13 | **"If you liked X → watch Y" chain** | Groq recommendations, 5-slide carousel. |

### D. Utility (people follow for it)

| ID | Format | Data |
|---|---|---|
| F14 | **What's Airing This Week** | TMDB `/tv/on_the_air` + `/trending/tv/week`, filtered to popular titles airing Mon–Sun |
| F15 | **Countdown** ("3 days until …") | Event override from TMDB `next_episode_to_air` of top-trending shows |
| F16 | **On This Day** ("premiered 20 years ago today") | TMDB `first_air_date` match on month/day, curated popular list |
| F17 | **TTT Wrapped (monthly)** | Aggregates for the month, reusing the "Year in TV" recap design (`src/lib/recap.ts`, `RecapImage`) |

### Weekly calendar

Release Radar is the backbone; the other formats fill the gaps.

Post times (UTC, via GitHub Actions): India 14:30 (8pm IST), US 23:30 (6:30pm ET). Retune after 3 weeks from Instagram Insights ("Most active times").

| Mon | Tue | Wed | Thu | Fri | Sat | Sun |
|---|---|---|---|---|---|---|
| **F18 Out This Week** | F11 Hot Take | F4 Decline Chart / F5 Receipt (alternate weeks) | **F20 Coming Next Week** | **F19 Just Dropped** | F1 Abandonment Index (fallback F8 Hidden Gem) | **F22 Trending Now** (built; F2 Leaderboard later) |

Overrides (replace the day's post): F21 Premiere/Finale Alert, F12 Rate the Finale, F15 Countdown for top-5 trending premieres, F17 on the 1st of the month.
Avoid repeats: don't reuse the same `tmdb_id` within 30 days. Check this against `social_posts.payload`.

---

## 5. Caption writer (Groq)

Prompt contract (JSON out):

```json
{
  "hooks": ["…5 options, ≤ 70 chars, first line must stop the scroll…"],
  "best_hook_index": 0,
  "caption": "hook + 1–3 short lines + question to drive comments + CTA",
  "hashtags": ["#tvshows", "#bingewatching", "…max 8, mix broad + show-specific…"],
  "alt_text": "accessibility description of slide 1"
}
```

Rules in the system prompt: use only the given facts; never mention "TV Time"; no spoilers beyond what the format needs (add "spoiler-free" for finale posts); English; ≤ 2,000 characters for IG, trimmed per platform (Bluesky 300, X 280).

---

## 6. Build phases & acceptance criteria

### Phase 0 — owner setup (manual)
- [ ] Create handles (Instagram + Facebook Page) with a TTT name, logo from `public/logo.png`, bio with `tvtime.online` link.
- [ ] Meta developer app + tokens (section 3), Facebook Page linked to the Instagram account.
- [ ] Add env vars in Vercel.

### Phase 1 — pipeline + Release Radar (approval mode, Instagram + Facebook)
- [ ] Migration `social_posts` applied (add to README "Database" list).
- [ ] `/api/og/social/[format]` renders F18, F19, F20 with real TMDB posters at 1080×1350 (TTT frame + "Data: TMDB" credit). Check them in a browser.
- [ ] `/api/cron/social-post` creates one draft per day (idempotent on `post_date`) and emails a preview with Approve/Skip links.
- [ ] Approve → publishes to Instagram, then the Facebook Page; results stored per platform; one failure doesn't block the others.
- [ ] `?dry=1` query param (still CRON_SECRET-protected) returns the generated post JSON without saving, for testing.
- [ ] README section "Social auto-post" added (how to run, env vars, how to approve).

### Phase 2 — all formats + aggregates
- [ ] F1–F3 SQL functions with the ≥ 20 users threshold + automatic fallbacks.
- [ ] Remaining formats F4–F17, F21 and the full calendar with overrides.
- [ ] 30-day no-repeat rule.

### Phase 3 — growth
- [ ] Reels: turn carousels into 7–10s vertical videos (Remotion or ffmpeg in a GitHub Action, since Vercel functions can't run long renders). Publish via the IG Reels container (`media_type=REELS`) **(verify)**.
- [ ] Add Threads, Bluesky, X, TikTok publishers (deferred platforms).
- [ ] Switch `SOCIAL_MODE=auto` after 2–3 clean weeks.
- [ ] PostHog: track sign-ups by `utm_source`/`utm_campaign`; monthly review → drop the bottom 2 formats, double the top 2.

---

## 7. Manual habits that automation can't replace

- Reply to every comment in the **first hour** after posting (the algorithm rewards early engagement).
- Comment thoughtfully on bigger TV/fan accounts' posts daily.
- Share the post to IG Stories with a poll or question sticker (the API can't add stickers).
- Reddit / fan communities: share genuinely useful posts (e.g. the Decline Chart) by hand, following each sub's rules.

## 8. Open questions for the owner

- Final handle name (`@ttt.tracker`, `@tttshows`, …)?
- Post time: 16:00 UTC default. Change if the audience is mostly in one region (check PostHog by country).
- ~~Real posters?~~ Decided: yes, TMDB posters with credit (section 1, rule 2).
- Which streaming services and region(s) first? Default: Netflix, Prime Video, Disney+, Max in `US`; add `IN` if the audience is there.
- Should `tvtime.online` stay as the link, given the impersonation concerns? A domain change would affect every CTA.
