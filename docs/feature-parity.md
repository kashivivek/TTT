# Feature parity: web, Android, Android TV, iOS

A feature ships only when every column it applies to is ✅ (or marked n/a with a reason).
Update this table in the same branch as the feature. Logic lives on the server (Supabase, API routes)
so the apps only display it.

Ported logic that must stay in step with the web: `native/android/.../data/Progress.kt` ↔ `src/lib/progress.ts`,
`data/Streaming.kt` ↔ `src/lib/streaming-links.ts`, `ExploreRepo.suggestForMe` ↔ `handleSuggestMe` in the dashboard,
`ui/Links.kt` ↔ `appPath()` in `src/lib/app-routes.ts`, `ProfileRepo.calendar` ↔ `src/app/calendar/page.tsx`,
`data/SocialRepo.kt` ↔ FavoriteButton / ReviewEditor / CommunityTab / EmotionMatrix, `data/Insights.kt` ↔ `src/lib/badges.ts` + ProfileInsights, `data/Extras.kt` ↔ `src/lib/plus.ts` + `src/lib/page-activity.ts`,
`data/Trivia.kt` + `ui/Trivia*ViewModel.kt` ↔ `src/lib/trivia/*`, `src/app/party`, `src/app/play` (same Realtime messages: native and web players and hosts mix in one game).

Legend: ✅ done · 🚧 in progress · ⬜ todo · n/a not applicable

| Feature | Web | Android (native) | Android TV (native) | iOS (native) |
|---|---|---|---|---|
| Sign in: email + password | ✅ | ✅ | ✅ | ⬜ |
| Sign up with terms + age | ✅ | ✅ | ✅ | ⬜ |
| Google sign-in | ✅ | ✅ (native picker needs `GOOGLE_WEB_CLIENT_ID`) | ✅ | ⬜ |
| Sign in with Apple | n/a | n/a | n/a | ⬜ |
| Forgot password | ✅ | ✅ | ✅ | ⬜ |
| Home: up next / waiting / movies | ✅ | ✅ | ✅ | ⬜ |
| Trending row | ✅ | ✅ | ✅ | ⬜ |
| Explore: AI suggestions, "Suggest me", trending | ✅ | ✅ | ✅ | ⬜ |
| Search | ✅ | ✅ | ✅ | ⬜ |
| Show / movie page: about, seasons, cast, where to watch | ✅ | ✅ | ✅ | ⬜ |
| Where to watch: change country | ✅ | ✅ (saved to `user_preferences`) | ✅ | ⬜ |
| Show / movie page: reviews, community tab | ✅ | ✅ (one page: review + community sections) | ✅ (rate with stars, read and react; type reviews and comments on phone/web) | ⬜ |
| Track / untrack, mark episodes, seasons, movies watched | ✅ | ✅ | ✅ | ⬜ |
| Episode emotion after watching | ✅ | ✅ (incl. 1-week snooze) | ✅ | ⬜ |
| Favourites, ratings | ✅ | ✅ (half stars) | ✅ (whole stars) | ⬜ |
| Upcoming calendar | ✅ | ✅ | ✅ | ⬜ |
| Profile: stats, recently watched | ✅ | ✅ | ✅ | ⬜ |
| Profile: badges, insights, year recap, favourites/reviews tabs | ✅ | ✅ (recap shares the /share/recap link) | ✅ (no share on TV) | ⬜ |
| Push notifications (new episodes) + email digest toggle | ✅ | ✅ (needs `google-services.json` in the build) | n/a (set on phone) | ⬜ |
| Open tvtime.online links in the app | n/a | ✅ | ✅ | ⬜ |
| Open streaming apps (Where to watch) | ✅ | ✅ | ✅ | ⬜ |
| Google TV "Watch Next" row | n/a | n/a | ✅ | n/a |
| Trivia Party: join on phone (/play) | ✅ | ✅ (also opens from the QR / tvtime.online/play links) | n/a | ⬜ |
| Trivia Party: host on TV (/party) | ✅ | n/a (phone opens the website to host) | ✅ | ⬜ |
| AI custom quiz | ✅ | n/a (hosting only) | ✅ | ⬜ |
| TTT Plus labels | ✅ | ✅ | ✅ (label only, no sheet) | ⬜ |
| What's new popup | ✅ | ✅ (own key `last_seen_native_whats_new`) | ✅ | ⬜ |
| Import (Netflix/TV Time CSV) | ✅ | n/a (web) | n/a | n/a |
| Account deletion, privacy, terms | ✅ | ✅ (opens website) | n/a | ⬜ |
| Feedback | ✅ | ✅ (opens /contact) | n/a | ⬜ |
| Analytics: screen log for the admin console (`log_page_view`) | ✅ | ✅ | ✅ | ⬜ |
| Analytics: PostHog / Vercel events | ✅ | n/a (web-only for now; admin console uses `log_page_view`) | n/a | n/a |
