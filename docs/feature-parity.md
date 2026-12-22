# Feature parity: web, Android, Android TV, iOS

A feature ships only when every column it applies to is ✅ (or marked n/a with a reason).
Update this table in the same branch as the feature. Logic lives on the server (Supabase, API routes)
so the apps only display it.

Ported logic that must stay in step with the web: `native/android/.../data/Progress.kt` ↔ `src/lib/progress.ts`,
`data/Streaming.kt` ↔ `src/lib/streaming-links.ts`, `ExploreRepo.suggestForMe` ↔ `handleSuggestMe` in the dashboard,
`ui/Links.kt` ↔ `appPath()` in `src/lib/app-routes.ts`, `ProfileRepo.calendar` ↔ `src/app/calendar/page.tsx`,
`data/SocialRepo.kt` ↔ FavoriteButton / ReviewEditor / CommunityTab / EmotionMatrix, `data/Insights.kt` ↔ `src/lib/badges.ts` + ProfileInsights, `data/Extras.kt` ↔ `src/lib/plus.ts` + `src/lib/page-activity.ts`,
`data/Trivia.kt` + `ui/Trivia*ViewModel.kt` ↔ `src/lib/trivia/*`, `src/app/party`, `src/app/play` (same Realtime messages: native and web players and hosts mix in one game).

iOS: SwiftUI app in `native/ios` (build steps: [native-release.md](native-release.md)). Its files mirror the Android ones by name (`Data/TitleRepo.swift` ↔ `data/TitleRepo.kt`, etc.).

Legend: ✅ done · 🚧 in progress · ⬜ todo · n/a not applicable

| Feature | Web | Android (native) | Android TV (native) | iOS (native) |
|---|---|---|---|---|
| Sign in: email + password | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Sign up with terms + age | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Google sign-in | ✅ | ✅ (native picker needs `GOOGLE_WEB_CLIENT_ID`) | ✅ | 🚧 code written, not yet built on a Mac |
| Sign in with Apple | n/a | n/a | n/a | 🚧 code written, not yet built on a Mac |
| Forgot password | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Home: up next / waiting / movies | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Trending row | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Explore: AI suggestions, "Suggest me", trending | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Search | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Show / movie page: about, seasons, cast, where to watch | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Where to watch: change country | ✅ | ✅ (saved to `user_preferences`) | ✅ | 🚧 code written, not yet built on a Mac |
| Show / movie page: reviews, community tab | ✅ | ✅ (one page: review + community sections) | ✅ (rate with stars, read and react; type reviews and comments on phone/web) | 🚧 code written, not yet built on a Mac |
| Track / untrack, mark episodes, seasons, movies watched | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Episode emotion after watching | ✅ | ✅ (incl. 1-week snooze) | ✅ | 🚧 code written, not yet built on a Mac |
| Favourites, ratings | ✅ | ✅ (half stars) | ✅ (whole stars) | 🚧 code written, not yet built on a Mac |
| Upcoming calendar | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Profile: stats, recently watched | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Profile: badges, insights, year recap, favourites/reviews tabs | ✅ | ✅ (recap shares the /share/recap link) | ✅ (no share on TV) | 🚧 code written, not yet built on a Mac |
| Push notifications (new episodes) + email digest toggle | ✅ | ✅ (needs `google-services.json` in the build) | n/a (set on phone) | 🚧 code written, not yet built on a Mac |
| Open tvtime.online links in the app | n/a | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Open streaming apps (Where to watch) | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Google TV "Watch Next" row | n/a | n/a | ✅ | n/a |
| Trivia Party: join on phone (/play) | ✅ | ✅ (also opens from the QR / tvtime.online/play links) | n/a | 🚧 code written, not yet built on a Mac |
| Trivia Party: host on TV (/party) | ✅ | n/a (phone opens the website to host) | ✅ | n/a (iPhone joins; hosting is on TV or web) |
| AI custom quiz | ✅ | n/a (hosting only) | ✅ | n/a (iPhone joins; hosting is on TV or web) |
| TTT Plus labels | ✅ | ✅ | ✅ (label only, no sheet) | 🚧 code written, not yet built on a Mac |
| What's new popup | ✅ | ✅ (own key `last_seen_native_whats_new`) | ✅ | 🚧 code written, not yet built on a Mac |
| Import (Netflix/TV Time CSV) | ✅ | n/a (web) | n/a | n/a |
| Account deletion, privacy, terms | ✅ | ✅ (opens website) | n/a | 🚧 code written, not yet built on a Mac |
| Feedback | ✅ | ✅ (opens /contact) | n/a | 🚧 code written, not yet built on a Mac |
| Analytics: screen log for the admin console (`log_page_view`) | ✅ | ✅ | ✅ | 🚧 code written, not yet built on a Mac |
| Analytics: PostHog / Vercel events | ✅ | n/a (web-only for now; admin console uses `log_page_view`) | n/a | n/a |
