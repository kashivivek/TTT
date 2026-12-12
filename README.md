# TV Time Tracker

A free, independent TV & movie tracker (a TV Time alternative) at **https://tvtime.online**.
One Next.js codebase powers the **website**, the **Android app** (phones + Android TV) and the **iOS app**.

- [For agents (read first)](#for-agents-read-first)
- [Features](#features)
- [Tech stack & architecture](#tech-stack--architecture)
- [New machine setup](#new-machine-setup)
- [Environment variables](#environment-variables)
- [Database (Supabase)](#database-supabase)
- [How progress tracking works](#how-progress-tracking-works)
- [Background job & notifications](#background-job--notifications)
- [Security model](#security-model)
- [Analytics](#analytics)
- [SEO & AdSense](#seo--adsense)
- [Mobile apps (Capacitor)](#mobile-apps-capacitor)
- [Android TV](#android-tv)
- [Release checklists](#release-checklists)
- [Gotchas](#gotchas)

---

## For agents (read first)

Any AI agent (Claude Code, Copilot, …) or new contributor should start here:

1. **Setup / health:** run `npm run doctor`. It tells you what's missing on this machine without changing anything. See [New machine setup](#new-machine-setup).
2. **What to work on:** [ROADMAP.md](ROADMAP.md) (pick items by ID). Bigger items have a detailed plan in [`docs/`](docs/) (e.g. [docs/social-autopost-plan.md](docs/social-autopost-plan.md) for R18).
3. **Before changing code:** read [Gotchas](#gotchas) and [Security model](#security-model). Validate with `npx tsc --noEmit` and `npx next build`.
4. **Hard rules:**
   - **Branding is "TTT".** Never use "TV Time" in store listings, store images, social posts or new UI copy (Google Play rejected the app for impersonation). Inside the app, keep any mention factual and minimal (e.g. the import screen describing the file to upload).
   - Never commit or print secrets; never put real values in `.env.local.example`.
   - Commit as `kashivivek@gmail.com`; install packages from the public npm registry (see Gotchas).
   - New tables → RLS + policies in a migration under `supabase/migrations/`, and list it in [Database](#database-supabase).
   - Keep this README current: when you add a feature, env var, script, cron or migration, update the matching section in the same change.

## Features

- **Tracking:** next episode to watch per show; one-tap "watched" with **Undo**; mark a whole season; "also mark earlier episodes?" prompt; unaired episodes can't be checked off.
- **Smart lists:** Shows (active) / Not Watched Recently (2+ weeks) / Upcoming / Completed; shows that get new seasons come back automatically.
- **Upcoming calendar** (`/calendar`): next 60 days of episodes for tracked shows + "recently aired".
- **Alerts:** daily email digest and push notifications (web push, Android FCM).
- **TV Time import:** upload the GDPR `.zip` export (runs in the browser) — history, movies, ratings, badges, favorites.
- **Discover:** trending, AI suggestions (Groq), where-to-watch per country (TMDB/JustWatch).
- **Community:** comments with display names, reactions, spoiler tags, delete own, report.
- **Engagement:** streaks, auto-awarded badges, favorites, shareable "year in TV" recap with OG image.
- **Public SEO pages:** server-rendered `/shows/[id]` and `/movies/[id]` with metadata + JSON-LD; sitemap of popular titles.
- **Policy pages:** `/about`, `/privacy`, `/terms`, `/contact` (+ footer on public pages).

## Tech stack & architecture

| Layer | Tech |
|---|---|
| Web app | Next.js 15 (App Router), React 19, Tailwind 3 |
| Auth + DB | Supabase (Postgres + Auth, RLS) — browser talks to Supabase directly with the anon key |
| Show data | TMDB API via our proxy `/api/tmdb` (key stays server-side) |
| Hosting | Vercel (+ Vercel Cron, Analytics, Speed Insights) |
| Email | Resend |
| AI | Groq (`/api/groq-suggestions`) |
| Product analytics | PostHog (HTTP capture, no SDK) |
| Mobile | Capacitor 8 — native shells that load https://tvtime.online |

Key folders:

```
src/app/                 routes (pages + API)
  api/tmdb               TMDB proxy (allow-listed paths, cached, rate-limited)
  api/groq-suggestions   AI suggestions (login required, rate-limited)
  api/feedback           feedback/contact form → Supabase + email to ADMIN_EMAIL
  api/delete-account     server-side account deletion (service role)
  api/cron/new-episodes  daily job: resurface shows + send alerts
  api/push/pending       service worker fetches web-push message text
  api/og/recap           OG image for shared recaps
  .well-known/           assetlinks.json (Android) + apple-app-site-association (iOS)
  shows/[id], movies/[id]  page.web.tsx (website-only SEO page) + *DetailsClient.tsx (interactive, shared)
  show/, movie/          page.app.tsx: app-only versions (/show?id=…), see "Mobile apps"
src/lib/
  progress.ts            next-episode logic (shared by web, importer and cron)
  tracking.ts            saves the "next episode" pointer for a show
  import-parser.ts       TV Time zip importer
  server-auth.ts         validate Supabase token in API routes, admin client, escapeHtml
  rate-limit.ts          best-effort per-instance limiter
  analytics.ts           PostHog + Vercel events (adds platform + tv flags)
  push-client.ts         web push + native push registration
  webpush.ts / fcm.ts    server senders (VAPID / Firebase HTTP v1), no SDKs
  native.ts / tv.ts      app/TV detection, D-pad focus navigation
src/components/          UI (NativeBridge, FocusNavigation, AdSenseScript, …)
supabase/migrations/     SQL to run in the Supabase SQL editor (in order)
android/ ios/            Capacitor native projects (committed)
mobile-shell/            old remote-mode app folder (unused since 1.2)
assets/                  source logo for app icons/splash (@capacitor/assets)
scripts/                 setup.sh (npm run setup/doctor), secrets.sh (backup/restore), build-app-bundle.mjs, android-dev/tv/keystore helpers
docs/                    detailed plans for larger roadmap items
```

## New machine setup

Goal: a fresh Mac goes from clone to running in a few minutes, with no tribal knowledge.

```bash
# 1. Prerequisites (one time): Node 22 (see .nvmrc), git. Android builds also need Android Studio.
git clone https://github.com/kashivivek/TTT.git && cd TTT
git config user.email kashivivek@gmail.com

# 2. Restore secrets from your encrypted backup (see "Secrets backup" below)
npm run secrets:restore -- ~/path/to/TTT-secrets-YYYYMMDD.tar.enc

# 3. Install + check everything (re-runnable)
npm run setup

# 4. Run
npm run dev                        # http://localhost:3000
```

No backup? `npm run setup` creates `.env.local` from the example. Fill it in from **Vercel → Project → Settings → Environment Variables** (see [Environment variables](#environment-variables)). Sensitive values can't be read back from Vercel. Get them again from each provider's dashboard (Supabase, TMDB, Groq, Resend, Firebase).

| Command | What it does |
|---|---|
| `npm run setup` | Checks tools, runs `npm ci` from the public registry, creates `.env.local` if missing, checks required keys and native secret files, type-checks. Never prints secret values. |
| `npm run doctor` | Same checks, but installs nothing. Use it whenever something feels off. |
| `npm run secrets:backup` | Encrypts all git-ignored secrets into `~/TTT-secrets-YYYYMMDD.tar.enc` (asks for a passphrase). |
| `npm run secrets:restore -- <file>` | Decrypts the backup back into the repo. |
| `npx tsc --noEmit` / `npx next build` | Type-check / production build check. |

On corporate VPN the network checks (npm registry, TMDB, Gradle) show as warnings, and `npm run setup` skips the install instead of failing halfway. Everything else still runs. Re-run off VPN to install.

### Secrets backup

These files are **not in git** and are needed to build or ship:

| File | Needed for | Source of truth if the backup is lost |
|---|---|---|
| `.env.local` | running the site locally | Vercel env vars + provider dashboards |
| `android/app/google-services.json` | Android push | Firebase → Project settings → Android app → download |
| `android/upload-keystore.jks` + `android/keystore.properties` | signing Play Store releases | **None.** Losing it means a Play Console upload-key reset (support request, takes days). Back it up. |

Run `npm run secrets:backup` after any of these change. Store the `.tar.enc` off the laptop (personal cloud drive) and the passphrase in a password manager. Never put either in the repo.

Production config lives in hosted services, not on any machine: Vercel (env vars, cron, domain), Supabase (DB, auth providers), Firebase, Play Console. A new machine needs nothing else.

## Environment variables

Set in **Vercel → Project → Settings → Environment Variables** (Production + Preview) and in `.env.local` for local dev.
`.env.local.example` is committed and must only ever contain **placeholders**.
`NEXT_PUBLIC_*` values are baked in at build time → **redeploy after changing them**.

| Variable | Required | Notes |
|---|---|---|
| `NEXT_PUBLIC_SUPABASE_URL`, `NEXT_PUBLIC_SUPABASE_ANON_KEY` | yes | Supabase → Settings → API |
| `SUPABASE_SERVICE_ROLE_KEY` | yes | **Sensitive.** Account deletion, cron, push lookup |
| `TMDB_API_KEY` | yes | server-only |
| `CRON_SECRET` | yes | **Sensitive.** `openssl rand -hex 32`. Vercel Cron sends it as `Authorization: Bearer …` |
| `GROQ_API_KEY` (+ `GROQ_MODEL`, `GROQ_API_URL`) | for AI | |
| `SOCIAL_APPROVE_SECRET` | for social | **Sensitive.** `openssl rand -hex 32`. Signs approve/skip links and slide image URLs |
| `SOCIAL_MODE`, `SOCIAL_REGIONS` | for social | `approval` (default) or `auto`; regions default `US,IN` |
| `IG_USER_ID`, `IG_ACCESS_TOKEN`, `FB_PAGE_ID`, `FB_PAGE_ACCESS_TOKEN` | for social | **Sensitive.** Meta Page token (does not expire). Setup: [docs/social-autopost-plan.md](docs/social-autopost-plan.md) |
| `RESEND_API_KEY` | for email | |
| `RESEND_FROM` | for user emails | e.g. `TV Time Tracker <alerts@tvtime.online>`; only after the domain is verified in Resend. Without it, digests to users are skipped |
| `ADMIN_EMAIL` | optional | where feedback/deletion notices go (default kashivivek@gmail.com) |
| `NEXT_PUBLIC_CONTACT_EMAIL` | optional | shown on policy pages (default tvtimetracker@zohomail.com) |
| `NEXT_PUBLIC_SITE_URL` | optional | default `https://tvtime.online` |
| `NEXT_PUBLIC_VAPID_PUBLIC_KEY` / `VAPID_PRIVATE_KEY` / `VAPID_SUBJECT` | for web push | generate once (command in `.env.local.example`); private key is **Sensitive**. Regenerating invalidates all web-push subscriptions |
| `NEXT_PUBLIC_POSTHOG_KEY` / `NEXT_PUBLIC_POSTHOG_HOST` | optional | `phc_…` project key (public), `https://us.i.posthog.com` |
| `NEXT_PUBLIC_ADSENSE_PUB_ID`, `NEXT_PUBLIC_ADSENSE_LEFT_SLOT`, `NEXT_PUBLIC_ADSENSE_RIGHT_SLOT` | optional | ad units hidden when slot is empty |
| `FIREBASE_SERVICE_ACCOUNT` | for app push | **Sensitive.** Firebase service-account JSON (raw or base64) |
| `NEXT_PUBLIC_NATIVE_PUSH_PLATFORMS` | for app push | `android` (later `android,ios`). Until set, the app shows "push coming soon" |
| `ANDROID_SHA256_CERT_FINGERPRINTS` | for app links | comma-separated, from Play Console → App integrity |
| `APPLE_TEAM_ID` | for iOS universal links | from Apple Developer account |

## Database (Supabase)

Run migrations **in order** in the Supabase SQL editor (when it warns about "RLS", choose **Run without RLS** — the scripts enable RLS themselves):

1. `20261003000000_retention_and_security.sql` — run on prod. Removes the old "Allow all access" policy, de-dupes `watch_history`, adds unique/perf indexes, new tables (`profiles`, `comment_reactions`, `comment_reports`, `notification_preferences`, `push_subscriptions`, `account_deletions`), enables RLS everywhere.
2. `20261004000000_native_push.sql` — run on prod. Adds `push_subscriptions.platform`.
3. `20261208000000_social_posts.sql` — run on prod. Adds `social_posts` and `social_blocklist` (RLS on, service role only) for the social auto-post.
4. `20261211000000_admin_analytics.sql` — run on prod. Adds `app_admins` (seeded with the owner), `page_activity` (daily screen views; writes only via `log_page_view()`), and `admin_stats()` (service role only) for the admin console.
5. `20261212000000_trivia_party.sql` — run on prod. Adds `/party` and `/play` to `log_page_view()`, and `trivia_games` (one row per finished game: pack, player count; written only via `log_trivia_game()`).

Schema facts worth remembering:

- `watch_history`: unique `(user_id, tmdb_id, season_number, episode_number)`; `media_type` CHECK is `movie|tv` only. Movies have null season/episode (rewatches allowed).
- `tracked_shows`: unique `(user_id, tmdb_id)`; `name` NOT NULL; `media_type` is also used as a **status** (see below).
- `user_ratings`: unique `(user_id, tmdb_id, media_type)` → one rating per title.
- `user_comments.id` is `uuid`.
- RLS: every user table = owner-only for `authenticated`. Public read: `user_comments`, `profiles`, `comment_reactions`, public `custom_lists`. `site_feedback` = insert-only. `account_deletions` = service role only.

Verify RLS anytime:

```sql
select c.relname, c.relrowsecurity,
       coalesce(json_agg(p.policyname) filter (where p.policyname is not null), '[]')
from pg_class c join pg_namespace n on n.oid = c.relnamespace and n.nspname = 'public'
left join pg_policies p on p.schemaname = 'public' and p.tablename = c.relname
where c.relkind = 'r' group by 1, 2 order by 1;
```

Activity check:

```sql
select
  (select count(*) from auth.users) as total_users,
  (select count(distinct user_id) from public.watch_history where watched_at > now() - interval '7 days')  as active_7d,
  (select count(distinct user_id) from public.watch_history where watched_at > now() - interval '30 days') as active_30d;
```

## How progress tracking works

`tracked_shows.media_type` doubles as the show's state, and `current_season/current_episode` mean different things per state (see `src/lib/progress.ts`):

| `media_type` | `episode_title` | `current_*` points to |
|---|---|---|
| `tv` | episode name | the **next episode to watch** (already aired) |
| `awaiting` | `Airs: YYYY-MM-DD - name` | the next episode (not aired yet) |
| `awaiting` | `Waiting for new episodes` | the **last watched** episode |
| `completed` | `Completed` | the last watched episode (show ended/canceled) |
| `movie` / `completed_movie` | — | watchlist / watched movie |

- `resolveNextAfter()` computes the next state after an episode; `refreshTrackState()` re-checks awaiting/completed rows.
- Refresh happens on dashboard load (throttled 12h per show) and in the daily cron for users with alerts on.
- `updated_at` = last activity; drives "Not Watched Recently" (>14 days).
- Legacy rows titled `Release date not yet confirmed` with episode 1 are treated as "next episode" pointers.

## Background job & notifications

- **Cron:** `vercel.json` → `GET /api/cron/new-episodes` daily at 14:00 UTC. Scoped to users with alerts enabled; stops TMDB work at 35s to stay under Vercel's 60s limit. Returns JSON counts.
- Manual run (off corporate network, never paste the secret into websites):
  ```bash
  read -s CRON_SECRET; curl -i -H "Authorization: Bearer $CRON_SECRET" https://tvtime.online/api/cron/new-episodes
  ```
- **Web push:** VAPID, no payload; the service worker (`public/sw.js`) fetches text from `/api/push/pending`.
- **Android push:** FCM HTTP v1 (`src/lib/fcm.ts`); tokens stored as `endpoint = native:android:<token>`, `platform = android`.
- **iOS push:** not wired yet (needs Apple Developer account + APNs key in Firebase).
- **Email:** Resend; only when `RESEND_FROM` is set.

## Security model

- Browser uses the Supabase anon key → **RLS is the only protection**; keep it on for every new table.
- Server routes validate the user's Supabase access token (`getUserFromRequest`); client calls use `authFetch()`.
- `/api/tmdb` only proxies allow-listed TMDB paths; responses are CDN-cached.
- AI, feedback, TMDB and push-pending endpoints are rate-limited (best-effort, per instance).
- All user text in emails goes through `escapeHtml`.
- Login/signup `?next=` redirects are restricted to same-site paths (`safeNext`).
- The service worker only caches static assets — never API or Supabase responses.

## Analytics

- **Vercel Analytics / Speed Insights:** traffic & performance (Vercel dashboard).
- **PostHog:** events sent via `track()` in `src/lib/analytics.ts`. Every event includes `platform` (`web|android|ios`) and `tv`.
  Events: `$pageview`, `$identify`, `sign_up`, `login`, `signup_prompt`, `track_show`, `untrack_show`, `mark_watched`, `mark_season_watched`, `undo_watched`, `show_completed`, `favorite`, `comment_posted`, `badge_earned`, `share_recap`, `notifications_enabled`, `ai_search`, `ai_suggest_me`, `import_completed`, `account_deleted`.
- Useful PostHog insights: Retention (`sign_up` → `mark_watched`, weekly), Trends (weekly unique `$pageview`), Funnel (`signup_prompt` → `sign_up` → `track_show` → `mark_watched`).

## SEO & AdSense

- Show/movie pages are server-rendered (ISR, 1 day), with canonical URLs, OG/Twitter tags and JSON-LD.
- Sitemap: `https://tvtime.online/sitemap.xml` (static pages + popular/trending titles, refreshed daily). Submitted in Google Search Console.
- `robots.txt` blocks `/api`, `/dashboard`, `/profile`, `/calendar`.
- AdSense: `ads.txt` in `public/`, `google-adsense-account` meta tag, script loads on the website only (`AdSenseScript`), never inside the apps.
- Domains (Vercel): `tvtime.online` = production; `www.tvtime.online` redirects to it (use 308).
- History: AdSense said "site down" for months because the homepage rendered empty HTML for crawlers; fixed Oct 2026 (homepage + show pages now render server-side), and policy pages were added.

## Mobile apps (Capacitor)

Since 1.2 the apps **ship the UI inside the app** (static export of the same Next.js code) and get data from tvtime.online. One codebase, two builds:

| | Website (`npm run build:web`) | App bundle (`npm run build:app` → `out/`) |
|---|---|---|
| Config | `next.config.mjs` default | `NEXT_PUBLIC_APP_BUNDLE=1` → `output: "export"` |
| Pages | `*.tsx`, `*.web.tsx`, all `.ts` routes/APIs, middleware | `*.tsx`, `*.app.tsx` (no server code) |
| Show/movie URLs | `/shows/123`, `/movies/123` (server-rendered, SEO) | `/show?id=123`, `/movie?id=123` |
| API calls | relative `/api/…` | `https://tvtime.online/api/…` (CORS in `src/middleware.ts` allows only the app origins) |

Rules when adding code:
- Link to titles with `mediaPath(type, id)` and call APIs through `authFetch` / `tmdbFetch` (`src/lib/app-routes.ts` handles both builds).
- A page that needs the server (`searchParams` on the server, `generateMetadata` with fetches, ISR) → name it `page.web.tsx` and, if the app needs it, add a client `page.app.tsx`.
- Don't use `window.location.origin` for links that leave the app (emails, shares) → use `SITE_URL`.
- The app's local server answers every page URL with `index.html`; the inline script in `layout.tsx` + `HomePage` route to the right page.

**Live updates** (`src/lib/live-update.ts`, `@capgo/capacitor-updater`, self-hosted, no Capgo account):
- `npm run build` (what Vercel runs) first builds the app bundle and publishes `public/app-bundle/<commit>.zip` + `latest.json` (sha256 checksum, `minNativeBuild`).
- The app checks `latest.json` on start/resume, downloads newer bundles in the background, and switches when the app goes to the background. A bundle that fails to start (no `notifyAppReady`) is rolled back automatically.
- So **web pushes still update the apps without a store release**. When a change needs new native code (plugin, permission, manifest), bump `versionCode` **and** `MIN_NATIVE_BUILD` in `scripts/build-app-bundle.mjs` so older installs don't receive bundles they can't run.
- Check a deploy: `https://tvtime.online/app-bundle/latest.json`.

| | |
|---|---|
| App ID | `online.tvtime.app` |
| Capacitor | 8 (Android target/compile SDK 36, min SDK 24; iOS via Swift Package Manager) |
| Plugins | app, app-launcher, push-notifications, splash-screen, status-bar, share, @capgo/capacitor-updater |
| User agent suffix | `TTTApp` |
| App origin | `https://localhost` (Android), `capacitor://localhost` (iOS) |

Native behaviour (`src/components/NativeBridge.tsx`): Android back button, deep links (`appUrlOpen`, mapped with `appPath()`; emailed sign-in links set the session from the URL hash), live updates, status bar, splash hide, push registration + tap-to-open. Ads, Vercel Analytics and the service worker are not included in the app.

Scripts (run **off the corporate VPN** — Gradle/Maven downloads are blocked there):

| Command | What it does |
|---|---|
| `npm run cap:sync` | build the app bundle + copy it, config and plugins into `android/` and `ios/` |
| `npm run android:run` | build the app bundle + install on a connected phone/TV/emulator |
| `npm run android:dev` | the app loads `npm run dev:lan` on your Mac instead of the bundle (live reload; phone + Mac on the same Wi-Fi) |
| `npm run android:apk` | debug APK → `android/app/build/outputs/apk/debug/app-debug.apk` |
| `npm run android:keystore` | create the Play upload key (`android/upload-keystore.jks` + `android/keystore.properties`, git-ignored — **back them up**) |
| `npm run android:bundle` | signed release bundle → `android/app/build/outputs/bundle/release/app-release.aab` |
| `npm run android` / `npm run ios` | open in Android Studio / Xcode (optional) |

Install on your phone: Settings → About phone → tap **Build number** ×7 → Developer options → **USB debugging** → connect → `npm run android:run`.

Icons & splash: generated from `assets/logo.png`:

```bash
npx @capacitor/assets generate --android --ios --iconBackgroundColor '#141414' --iconBackgroundColorDark '#141414' --splashBackgroundColor '#141414' --splashBackgroundColorDark '#141414'
```

Notification icon: `android/app/src/main/res/drawable/ic_stat_notify.xml` (white "T" silhouette; Android tints it). Accent color `#FFD200` in `res/values/colors_ttt.xml`.

### Android push setup (Firebase)

1. Firebase console → project → **Add app → Android** → package `online.tvtime.app`.
2. Put `google-services.json` in `android/app/` (git-ignored; re-download from Firebase → Project settings if lost).
3. Project settings → Service accounts → **Generate new private key** → Vercel `FIREBASE_SERVICE_ACCOUNT` (Sensitive).
4. Vercel `NEXT_PUBLIC_NATIVE_PUSH_PLATFORMS=android` → redeploy.

### Deep links

- Android: intent filter for `https://tvtime.online` (autoVerify) + `/.well-known/assetlinks.json` built from `ANDROID_SHA256_CERT_FINGERPRINTS`.
- iOS: `/.well-known/apple-app-site-association` from `APPLE_TEAM_ID`; also needs the Associated Domains capability in Xcode (`applinks:tvtime.online`).

### iOS (prepared, not published)

- `npm run ios` opens Xcode; runs in the Simulator without an account.
- Needs: Apple Developer account ($99/yr), signing team in Xcode, APNs key uploaded to Firebase, iOS push wiring (APNs token → FCM), Associated Domains, `APPLE_TEAM_ID`.
- Risk: App Review guideline 4.2 (web-wrapper apps) — lower now that the UI ships inside the app.

## Admin console

`/admin` (link in Profile, shown only to admins). Admins are rows in `app_admins` (add one in the SQL editor: `insert into app_admins (user_id) select id from auth.users where email = '...';`). `/api/admin/stats` checks the caller is in `app_admins`, then calls `admin_stats(days)`. Shows accounts, active users (today/7/30 days), who came back vs never came back, D1/D7/D30 retention, weekly cohorts, most used screens, platforms, feature usage, newest and most active accounts.
- **Activity** = screen views + sign-ins + anything watched/rated/commented/favorited/reacted, on or after the sign-up day.
- **Screen views** are logged by `src/lib/page-activity.ts` (called from `AnalyticsTracker`) through `log_page_view()`, which only accepts known screens. Signed-out visitors are counted without any identifier. Web and app URLs map to one name (`/shows/123` and `/show?id=123` are both `/show`); dashboard tabs count separately.

## Trivia Party

Roadmap R21. `/party` is the host screen (TV, laptop): pick a pack, show a 4-letter code and QR, run the game. Phones open `/play?code=ABCD` in a browser (no install, no account) and only send answers.
- **Live link**: Supabase Realtime channel `trivia:<CODE>` (broadcast + presence, nothing stored). The host is the referee: it keeps the answers, times each question (20s), scores (500–1000 points, faster = more), and broadcasts the state. Phones never see the right answer before the reveal.
- **Questions**: `/api/trivia/questions` builds them from TMDB (`src/lib/trivia/build.ts`): guess the title from a blurred still, who plays a character, first year, first network or season count, highest rated. Every right answer is TMDB data. It skips documentaries, reality/talk shows and real-crime titles, and honours `social_blocklist`.
- **Packs**: Trending, Avengers: Doomsday, Dune (fixed TMDB ids), Bollywood, Sitcoms, Marvel, and "Our watchlist" (host's tracked titles, signed in).
- **Create your own (AI)**: signed-in hosts type an idea; `POST /api/trivia/questions` asks Groq (`src/lib/groq.ts`, shared with Explore suggestions) for "Title (year)" picks, keeps only TMDB matches whose name and year agree, then builds questions from TMDB as usual. 15 quizzes per user per hour.
- Labelled TTT Plus, free for a limited time (`src/lib/plus.ts`). Finished games are counted in the admin console.

## Social auto-post (Instagram + Facebook)

Roadmap R18, plan in [docs/social-autopost-plan.md](docs/social-autopost-plan.md). Job `/api/cron/social-post?region=IN|US` is triggered by `.github/workflows/social-post.yml` (not Vercel cron, which Hobby limits to 2): India 14:30 UTC (8pm IST), US 23:30 UTC (6:30pm ET). It builds a carousel with real TMDB posters: Mon Out This Week, Thu Coming Next Week, Fri Just Dropped (**Release Radar**), Sun Trending Now (alternates movies/shows weekly). Needs GitHub repo secrets `SITE_URL` and `CRON_SECRET`. Code: `src/lib/social/`; images at `/api/og/social/radar` (signed URLs); approve/skip at `/api/social/approve|skip` (GET shows a confirm button, POST acts).
- Default `SOCIAL_MODE=approval`: drafts are stored in `social_posts` and emailed (Resend) with Approve/Skip links. `auto` publishes immediately.
- Test without saving or posting: `curl -H "Authorization: Bearer $CRON_SECRET" "<site>/api/cron/social-post?dry=1&format=out-this-week&region=IN"`.
- Takedown: insert the title's `tmdb_id` into `social_blocklist` and set the post's `status='removed'`.
- Run `supabase/migrations/20261208000000_social_posts.sql` before deploying.

## Android TV

The same APK runs on Android TV:

- Manifest: `LEANBACK_LAUNCHER` category, `android.software.leanback` and `touchscreen` **not required**, `android:banner="@drawable/tv_banner"` (placeholder: `res/drawable-xhdpi/tv_banner.png`, 640×360 — replace with a designed banner incl. app name).
- TV mode (`src/lib/tv.ts`, `src/components/FocusNavigation.tsx`): detected when the Android app has no touch points. Adds `html.tv-mode` → strong yellow focus ring, D-pad spatial navigation (left/right stay on the same row), auto-focus on page change.
- Clickable `.cursor-pointer` cards get `tabindex`/`role="button"` and open with Enter/OK (also improves keyboard access on the website).
- Screen size: TVs report a 960 px viewport (tablet layout, looks zoomed). On TV, `MainActivity` enables wide viewports and `FocusNavigation` sets `<meta name="viewport" content="width=1280">` → desktop layout. Change `TV_VIEWPORT_WIDTH` to adjust (bigger = smaller content).
- Test in a desktop browser: `https://tvtime.online/?tv=1` (arrow keys), `?tv=0` to turn off.
- Install on a TV: Settings → Device Preferences → About → Build ×7 → enable debugging → `adb connect <tv-ip>` → `npm run android:run`.
- Play Console: Release → Advanced settings → **Form factors → Android TV** (separate TV review; needs TV screenshots + banner).
- **TV emulator on this Mac:** `npm run android:tv` (off VPN). The first run downloads the Android TV image and creates the `TTT_Android_TV` AVD, then installs and starts the app. Arrow keys = D-pad, Enter = OK, Esc = Back. Streaming apps (Netflix etc.) aren't available on emulators, so only the "not installed" message can be tested there.

### Where to Watch links (`src/lib/streaming-links.ts`)

TMDB/JustWatch only provide a TMDB page link, so each provider button opens the service itself:
- **Website / phone app:** the service's search URL for the title (e.g. `netflix.com/search?q=`). On Android, the installed app opens it when it handles the link, otherwise the browser does.
- **Android TV app:** launches the installed app by package name via `@capacitor/app-launcher` (lands on the app home; Netflix etc. don't accept title search from other apps). If it isn't installed, a hint appears.
- Unknown providers fall back to the TMDB watch page.
- Adding a service: add it to `SERVICES` **and** its package names to `<queries>` in `AndroidManifest.xml` (native change → new bundle).
- Keep the "Streaming availability by JustWatch" credit (TMDB terms).
- **Exact title pages:** `/api/watch-links` looks up the title on Wikidata (TMDB ID → Netflix/Disney+/Prime/Apple TV/Max/Hulu IDs + each service's URL pattern), cached 1 day, links restricted to each service's own domain. Missing → search link.

### "Finished it?" reminders (`src/lib/watch-reminder.ts`)

- In the apps, opening a streaming service schedules a local notification (episodes: 60 min; movies: runtime + 15 min) via `@capacitor/local-notifications`. One pending reminder per title.
- Tapping it opens the title with `?watched=S-E` (or `1` for movies) → `WatchedPrompt` banner → one tap marks it watched and moves the show pointer.
- Only if notification permission is already granted; website users don't get it.

### Google TV home row (`src/lib/watch-next.ts` + `WatchNextPlugin.java`)

- On TV, the app publishes up to 10 "next episode" cards (tracked shows in state `tv`) and 5 watchlist movies to the Android TV / Google TV **Watch Next** row. Refreshed on login and when the app goes to the background.
- Cards open the app at `https://tvtime.online/shows/<id>` (explicit intent to this app) → mapped to the in-app page.
- Cards the user removed from the row are not re-added. Needs `androidx.tvprovider` + `WRITE_EPG_DATA` permission (native change).

## Release checklists

**Web (Vercel)**
1. `npx tsc --noEmit && npm run build` (builds the app bundle and the website)
2. Run any new SQL in `supabase/migrations/` **before** deploying code that needs it.
3. Commit as `kashivivek <kashivivek@gmail.com>` and push → Vercel deploys `main`.
4. Smoke test: login, mark watched + Undo, show page logged-out, `/calendar`, PostHog live events.

**Android (Play Console)**
1. Bump `versionCode` / `versionName` in `android/app/build.gradle` (only for native changes; also raise `MIN_NATIVE_BUILD` if the web code depends on them).
2. Off VPN: `npm run android:bundle`.
3. Upload the `.aab` → Internal testing → promote.
4. First release only: copy App signing SHA-256 → `ANDROID_SHA256_CERT_FINGERPRINTS`; privacy policy URL `https://tvtime.online/privacy`.

## Store listing images

Ready-to-upload Play Console images live in `store-assets/play/` (made-up show titles and service names on purpose — real posters/logos risk copyright rejections):

| Play Console field | File(s) | Size |
|---|---|---|
| App icon | `app-icon-512.png` | 512×512 |
| Feature graphic | `feature-graphic-1024x500.jpg` | 1024×500 |
| Phone screenshots | `phone/01…08` | 1080×1920 |
| 7-inch tablet screenshots | `tablet-7in/01…08` | 1200×1920 |
| 10-inch tablet screenshots | `tablet-10in/01…08` | 1600×2560 |
| Foldable unfolded 4:3 (required) | `foldable/unfolded-4x3/01…08` | 1600×1200 |
| Foldable unfolded 1:1 (required) | `foldable/unfolded-1x1/01…08` | 1800×1800 |
| Foldable folded 10:16 (required) | `foldable/folded-10x16/01…08` | 1000×1600 |
| Android TV screenshots | `tv/01…04` | 1920×1080 |
| Android TV banner | `tv/tv-banner-1280x720.png` | 1280×720 (also used in-app as `res/drawable-xhdpi/tv_banner.png`) |

To change text/layouts: edit `store-assets/templates/screens.html`, then run `sh store-assets/render.sh` (uses headless Chrome).

## Gotchas

- **Corporate network:** tvtime.online (McAfee block page), TMDB and Gradle downloads are blocked on the work network/VPN. Test the site from a phone on mobile data; build Android off VPN. SSR show pages can't be rendered locally on that network.
- **npm registry:** the machine defaults to an internal registry. Install packages with `--registry=https://registry.npmjs.org` so `package-lock.json` keeps public URLs (Vercel can't reach the internal one). Check: `grep '"resolved"' package-lock.json | grep -vc registry.npmjs.org` → `0`.
- **Secrets:** never put real values in `.env.local.example`, chat tools or online curl runners. If a secret leaks, rotate it in Vercel and redeploy.
- **Git identity:** commit with the personal account (`kashivivek@gmail.com`), never a work email.
- **New tables:** always enable RLS + add policies in a migration, or the anon key exposes them.
- **Capacitor:** `android/app/src/main/assets` and `ios/App/App/public` are generated by `cap sync` (git-ignored) — run `npm run cap:sync` before native builds.
- **Stale types:** after renaming pages, `tsc` may complain about `.next/types/...` → `rm -rf .next` and rebuild.
- **Stale code in `npm run dev`:** the service worker is only registered in production (dev chunk names never change, so it would serve old code forever, e.g. `Cannot read properties of undefined (reading 'call')`). Dev also builds into `.next-dev`, so `next build` can't break a running dev server. If a browser still shows old code: DevTools → Application → Service workers → Unregister, then hard-reload.
- **Java 21 for Android builds:** Capacitor plugins need a Java 21 toolchain. If Gradle says "Cannot find a Java installation … languageVersion=21", add to `~/.gradle/gradle.properties`: `org.gradle.java.installations.paths=/Applications/Android Studio.app/Contents/jbr/Contents/Home` (Android Studio's bundled JDK 21), then `cd android && ./gradlew --stop`.
- **Maven Central blocked:** if Gradle fails with `Could not GET https://repo.maven.apache.org/...` even off VPN, this network blocks that host. `~/.gradle/init.d/maven-central-mirror.gradle` (machine-local, not in the repo) rewrites it to `https://repo1.maven.org/maven2/` (same content). Google's `maven-central.storage-download.googleapis.com` mirror dropped connections here.

## License

MIT
