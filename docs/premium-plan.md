# TTT Plus: free vs paid plan (draft)

Roadmap: **R22** (Plus), **R21** (Trivia). Status: plan only, nothing built. Owner decisions are marked **(decide)**.

## Principles

1. **Tracking stays free forever.** Marking episodes, the watch list, alerts, Upcoming and Explore are the reason people install. Paywalling them kills growth.
2. **Plus sells fun and polish, not basics:** trivia, deeper stats, no ads, personalisation.
3. **Cheap and regional.** Small price, priced per country (Play supports this).
4. **Never "TV Time"** in any paid copy or store listing (Play impersonation rejection).

## What is free vs Plus

| Area | Free | Plus |
|---|---|---|
| Tracking, lists, Upcoming, Explore, alerts | Full | Full |
| Ads (AdSense on web) | Shown | **None** |
| Trivia | 1 daily quiz (5 questions), streak, global leaderboard | **Unlimited quizzes**, packs per show you track, challenge a friend, streak freeze |
| Stats | Basic stats + yearly recap | **Advanced stats**: hours by service/genre/month, binge patterns, "taste profile", monthly Wrapped |
| Custom lists | Up to 3 | Unlimited, plus custom covers |
| Personalisation | Default theme | **Themes and app icons** (Android), badge flair on comments |
| Data | Import | **Export** (CSV/JSON) and early access to new features |

## Pricing (decide)

| Market | Monthly | Yearly |
|---|---|---|
| US | $1.99 | $14.99 |
| India | ₹49 | ₹399 |

Start with yearly as the highlighted option, plus a 7-day free trial. Review after 60 days using the admin console (conversion %, churn).

## Trivia (R21) design

- **Daily quiz:** 5 questions, same for everyone each day (shareable result card like Wordle: "TTT Trivia #12 — 4/5 🟨🟨🟨🟨⬛").
- **Show packs (Plus):** 10 questions about one show the user tracks, unlocked by watching (no spoilers past the user's progress).
- **Question source:** generated from TMDB facts (cast, characters, season/episode titles, air years, ratings) so every answer is checkable. Groq only writes the wording and wrong options; the right answer always comes from TMDB data. "Report a wrong question" button.
- **Spoiler safety:** questions about a show only use seasons the user has watched.
- **Growth loop:** daily share card, friend challenges, leaderboards per country (US, India).
- **Tables:** `trivia_questions`, `trivia_attempts` (RLS: users see only their own attempts), leaderboard view.

## Billing (how money is taken)

- **Android app:** Google Play Billing is required for digital features (Play policy). Use a Capacitor billing plugin or RevenueCat (free tier up to a revenue cap) to keep receipts and renewals simple. Google takes 15% on subscriptions.
- **Web:** Stripe (US) and Razorpay (India, UPI) **(decide: web payments now or Android-only first)**.
- **Entitlement:** one `subscriptions` table in Supabase (user_id, plan, status, renews_at, store), written only by verified store webhooks (service role). The app reads `is_plus` from it; RLS lets users read only their own row.
- **iOS later** (R14), via Apple in-app purchase.

## Before charging money

- Terms update: subscription terms, renewals, refunds, cancellation (C6 follow-up).
- Privacy update: payment processors listed.
- Business setup (C11: LLC, bank account) and tax registration; Google handles sales tax for Play purchases.
- Play Console: merchant account, subscription products, regional prices.

## Phases

1. **Trivia free (R21):** daily quiz + share card + streaks. Measure daily players in the admin console.
2. **Plus v1 (R22):** ad-free + unlimited trivia + advanced stats, Android via Play Billing.
3. **Plus v2:** themes/icons, export, friend challenges; web payments; iOS.
