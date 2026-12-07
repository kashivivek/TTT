# Social auto-post plan (Instagram, Threads, Bluesky, X)

Goal: publish **one post a day**, generated automatically from TMDB data, aggregated TTT user data and Groq. Each post links back to https://tvtime.online, so it brings in followers and sign-ups.

Roadmap item: **R18** in [ROADMAP.md](../ROADMAP.md).

> Written for a coding agent (Claude Code / Copilot) to pick up. Read the README first ("Tech stack", "Database", "Background job", "Gotchas").
> Items marked **(verify)** are platform details that change often. Check the official docs before building on them.

---

## 1. Ground rules (do not skip)

1. **Brand = "TTT" only.** Never write "TV Time" in captions, images, handles or bios. Google Play already rejected the app for impersonating TV Time, and social platforms enforce the same policy.
2. **No real posters or logos by default.** Use typographic, chart and receipt-style designs with the TTT palette (`#141414` background, `#FFD200` yellow, as in `store-assets/templates/screens.html`). Optional: TMDB backdrops with a "Data: TMDB" credit, behind a per-format flag (`allowArt`). Studio images are copyrighted.
3. **User data = aggregates only.** Only publish a stat when **≥ 20 distinct users** contributed to it. Never show names, display names, comments or anything traceable to one person.
4. **Approval mode first.** For the first 2–3 weeks the cron only creates **drafts** and emails a preview. Nothing is published until it's approved. Afterwards switch to `SOCIAL_MODE=auto`, which publishes unless vetoed.
5. **Never automate Reddit.** Post there by hand.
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
       5. if approved → publish to each enabled platform, store remote ids / errors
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
| `src/lib/social/publish/instagram.ts`, `threads.ts`, `bluesky.ts`, `x.ts` | one publisher per platform, same interface |
| `src/app/api/social/approve/route.ts`, `skip/route.ts` | approval links (HMAC token from `SOCIAL_APPROVE_SECRET`) |
| `vercel.json` | add the second cron entry |

### Publisher interface

```ts
interface Publisher {
  id: "instagram" | "threads" | "bluesky" | "x";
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
| `THREADS_USER_ID`, `THREADS_ACCESS_TOKEN` | Threads API |
| `BLUESKY_HANDLE`, `BLUESKY_APP_PASSWORD` | Bluesky app password (Settings → App passwords) |
| `X_API_KEY`, `X_API_SECRET`, `X_ACCESS_TOKEN`, `X_ACCESS_SECRET` | optional; X write access depends on the current paid tier **(verify)** |

Existing vars reused: `CRON_SECRET`, `SUPABASE_SERVICE_ROLE_KEY`, `TMDB_*`, `GROQ_*`, `RESEND_*`, `ADMIN_EMAIL`, `NEXT_PUBLIC_SITE_URL`.

---

## 3. Platform notes

| Platform | Flow | Setup (owner does this, needs personal login) |
|---|---|---|
| **Instagram** | Single image: `POST /{ig-user-id}/media` (`image_url`, `caption`) → `POST /{ig-user-id}/media_publish` (`creation_id`). Carousel: create each child with `is_carousel_item=true`, then a `CAROUSEL` container with `children`, then publish. Poll container `status_code` until `FINISHED` before publishing. Daily publish cap ~100/24h **(verify)**. | 1. Create IG account `@ttt.tracker` (or similar, no "tvtime"). 2. Switch to Professional (Creator/Business). 3. Create a Meta developer app (Business type). 4. Either "Instagram API with Instagram Login" or link a Facebook Page + "Instagram Graph API" **(verify which Meta currently recommends)**. 5. Permissions: `instagram_business_basic`, `instagram_business_content_publish` (or legacy `instagram_basic`, `instagram_content_publish`). 6. Generate a long-lived token; note the refresh/expiry rules. |
| **Threads** | `POST /{threads-user-id}/threads` (`media_type=IMAGE|TEXT|CAROUSEL`, `image_url`, `text`) → `POST /{threads-user-id}/threads_publish`. | Add the Threads use case to the same Meta app; permissions `threads_basic`, `threads_content_publish`. |
| **Bluesky** | `@atproto/api`: `agent.login()` → `uploadBlob(image)` → `agent.post({ text, embed: images, facets })`. 300-char limit. | Create account, app password. Easiest one. Do it first to test the pipeline. |
| **X** | v2 `POST /2/tweets` + media upload. | Optional; check pricing and limits first. |
| **TikTok** | Content Posting API needs an app audit before public posting. | Phase 3+, only if Reels work. |

Token refresh: add a small weekly cron, or a check inside the daily job, that refreshes long-lived Meta tokens before they expire. It should email `ADMIN_EMAIL` if refresh fails.

---

## 4. Content formats

Every format gives Groq a **facts object**, and the caption must only use those facts (no made-up numbers). Captions end with a CTA: *"Track yours free → tvtime.online"* (link in bio on IG). Use UTM links: `?utm_source=<platform>&utm_medium=social&utm_campaign=<format>`.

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

| Mon | Tue | Wed | Thu | Fri | Sat | Sun |
|---|---|---|---|---|---|---|
| F14 Airing This Week | F11 Hot Take | F4 Decline Chart / F5 Receipt (alternate weeks) | F9 Emoji Guess | F8 Hidden Gem | F1 Abandonment Index (fallback F7) | F2 Leaderboard + F9 answer (fallback F16) |

Overrides (replace the day's post): F12 Rate the Finale, F15 Countdown for top-5 trending premieres, F17 on the 1st of the month.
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
- [ ] Create handles (IG, Threads, Bluesky) with a TTT name, logo from `public/logo.png`, bio with `tvtime.online` link.
- [ ] Meta developer app + tokens (section 3). Bluesky app password.
- [ ] Add env vars in Vercel.

### Phase 1 — pipeline + 3 formats (approval mode)
- [ ] Migration `social_posts` applied (add to README "Database" list).
- [ ] `/api/og/social/[format]` renders F14, F5, F9 at 1080×1350. Check them in a browser.
- [ ] `/api/cron/social-post` creates one draft per day (idempotent on `post_date`) and emails a preview with Approve/Skip links.
- [ ] Approve → publishes to Bluesky, then Instagram, then Threads; results stored per platform; one failure doesn't block the others.
- [ ] `?dry=1` query param (still CRON_SECRET-protected) returns the generated post JSON without saving, for testing.
- [ ] README section "Social auto-post" added (how to run, env vars, how to approve).

### Phase 2 — all formats + aggregates
- [ ] F1–F3 SQL functions with the ≥ 20 users threshold + automatic fallbacks.
- [ ] Remaining formats F4, F6–F8, F10–F13, F15–F17 and the full calendar with overrides.
- [ ] 30-day no-repeat rule.

### Phase 3 — growth
- [ ] Reels: turn carousels into 7–10s vertical videos (Remotion or ffmpeg in a GitHub Action, since Vercel functions can't run long renders). Publish via the IG Reels container (`media_type=REELS`) **(verify)**.
- [ ] X publisher (if the tier allows), TikTok later.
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
- Allow TMDB backdrops (`allowArt`) or stay fully typographic?
- Should `tvtime.online` stay as the link, given the impersonation concerns? A domain change would affect every CTA.
