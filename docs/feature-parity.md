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
| Get-the-app banner on phone browsers (Play on Android, App Store on iPhone) | ✅ | n/a | n/a | n/a (Safari Smart App Banner; our bar once the app is live) |
| Sign in: email + password | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Sign up with terms + age | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Google sign-in | ✅ | ✅ (native picker needs `GOOGLE_WEB_CLIENT_ID`) | ✅ | 🧪 built, in TestFlight testing |
| Sign in with Apple | n/a | n/a | n/a | 🧪 built, in TestFlight testing |
| Forgot password | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Home: up next / waiting / movies | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Trending row | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Explore: AI suggestions, "Suggest me", trending | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Search | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Show / movie page: about, seasons, cast, where to watch | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Where to watch: change country | ✅ | ✅ (saved to `user_preferences`) | ✅ | 🧪 built, in TestFlight testing |
| Show / movie page: reviews, community tab | ✅ | ✅ (one page: review + community sections) | ✅ (rate with stars, read and react; type reviews and comments on phone/web) | 🧪 built, in TestFlight testing |
| Track / untrack, mark episodes, seasons, movies watched | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Episode emotion after watching | ✅ | ✅ (incl. 1-week snooze) | ✅ | 🧪 built, in TestFlight testing |
| Favourites, ratings | ✅ | ✅ (half stars) | ✅ (whole stars) | 🧪 built, in TestFlight testing |
| Upcoming calendar | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Profile: stats, recently watched | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Profile: badges, insights, year recap, favourites/reviews tabs | ✅ | ✅ (recap shares the /share/recap link) | ✅ (no share on TV) | 🧪 built, in TestFlight testing |
| Push notifications (new episodes) + email digest toggle | ✅ | ✅ (needs `google-services.json` in the build) | n/a (set on phone) | 🧪 built, in TestFlight testing |
| Open tvtime.online links in the app | n/a | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Open streaming apps (Where to watch) | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Google TV "Watch Next" row | n/a | n/a | ✅ | n/a |
| Trivia Party: join on phone (/play) | ✅ | ✅ (also opens from the QR / tvtime.online/play links) | n/a | 🧪 built, in TestFlight testing |
| Trivia Party: host on TV (/party) | ✅ | n/a (phone opens the website to host) | ✅ | n/a (iPhone joins; hosting is on TV or web) |
| AI custom quiz | ✅ | n/a (hosting only) | ✅ | n/a (iPhone joins; hosting is on TV or web) |
| TTT Plus labels | ✅ | ✅ | ✅ (label only, no sheet) | 🧪 built, in TestFlight testing |
| What's new popup | ✅ | ✅ (own key `last_seen_native_whats_new`) | ✅ | 🧪 built, in TestFlight testing |
| Import (Netflix/TV Time CSV) | ✅ | n/a (web) | n/a | n/a |
| Account deletion, privacy, terms | ✅ | ✅ (opens website) | n/a | 🧪 built, in TestFlight testing |
| Feedback | ✅ | ✅ (opens /contact) | n/a | 🧪 built, in TestFlight testing |
| Analytics: screen log for the admin console (`log_page_view`) | ✅ | ✅ | ✅ | 🧪 built, in TestFlight testing |
| Analytics: PostHog / Vercel events | ✅ | n/a (web-only for now; admin console uses `log_page_view`) | n/a | n/a |
