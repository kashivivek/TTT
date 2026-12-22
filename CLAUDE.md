# Agent instructions

Read [README.md](README.md) → "For agents (read first)" before doing anything. It covers setup (`npm run doctor`), the roadmap, plans in `docs/`, and the hard rules (TTT branding, secrets, git identity, npm registry, RLS). Those rules apply to everything below.

## Stack and platforms
- Next.js 15 / React 19 / Tailwind, Supabase (migrations in `supabase/migrations/`), hosted on Vercel (`main` auto-deploys, cron in `vercel.json`).
- Capacitor 8 wraps the web app: Android (`online.tvtime.app`, Play production, live 1.3 / code 4), Android TV, iOS (not shipped).
- A feature must work on: web, Android phone, Android TV. Check iOS does not break.
- Native apps are being built (Kotlin/Compose in `native/android` for phone + TV; SwiftUI iOS next). Until they replace `/android`, the Capacitor app stays live. Every feature updates [docs/feature-parity.md](docs/feature-parity.md) in the same branch; it ships when all applicable columns are done. Keep business logic on the server (Supabase / API routes), not in the apps.

## Working from the phone
- A phone idea gets a 4-bullet spec (Goal, UI/UX flow, Files affected, Verification). Then wait for "go".
- Token discipline: `rg` for exact lines; `npx tsc --noEmit` during work; full `npm run build` only for release; replies under 5 bullets; no full files in chat.
- Test changes yourself only when cheap.

## "ship it"
1. `npx tsc --noEmit` and `npm run lint`; stop on failure.
2. Bump version. Web-only: `package.json` version. Native change: also `versionCode`/`versionName` in `android/app/build.gradle` (and `MIN_NATIVE_BUILD` if web code needs it).
3. `npm run build`. If native: off VPN, `npm run android:bundle`.
4. Commit on a feature branch (as kashivivek@gmail.com), merge to `main`, tag `vX.Y.Z`, push `main` and tags.
5. Run new SQL migrations BEFORE the push (Vercel deploys `main` on push = production).
6. Android only: `node scripts/play_publish.js release <notes.txt>` (production). `node scripts/play_publish.js check` is read-only.
- No test tracks or preview links. Stop on any failure.

## "revert it"
- Restore the previous tag's code as a NEW commit (`git revert` / checkout old tree), ship it with a higher version. Never rewrite history.
- Warn first if migrations ran since that tag; they are not undone. Play cannot roll back: ship a higher versionCode.
- Vercel fallback: promote the previous deployment in the Vercel dashboard.
