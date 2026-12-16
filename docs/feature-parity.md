# Feature parity: web, Android, Android TV, iOS

A feature ships only when every column it applies to is ✅ (or marked n/a with a reason).
Update this table in the same branch as the feature. Logic lives on the server (Supabase, API routes)
so the apps only display it.

Ported logic that must stay in step with the web: `native/android/.../data/Progress.kt` ↔ `src/lib/progress.ts`,
`data/Streaming.kt` ↔ `src/lib/streaming-links.ts`, `ExploreRepo.suggestForMe` ↔ `handleSuggestMe` in the dashboard.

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
| Where to watch: change country | ✅ | ⬜ (uses saved country) | ⬜ | ⬜ |
| Show / movie page: reviews, community tab | ✅ | ⬜ | ⬜ | ⬜ |
| Track / untrack, mark episodes, seasons, movies watched | ✅ | ✅ | ✅ | ⬜ |
| Episode emotion after watching | ✅ | ⬜ | ⬜ | ⬜ |
| Favourites, ratings | ✅ | ⬜ | ⬜ | ⬜ |
| Calendar | ✅ | ⬜ | ⬜ | ⬜ |
| Profile, stats, badges, year recap | ✅ | ⬜ | ⬜ | ⬜ |
| Push notifications + reminders | ✅ | ⬜ | ⬜ | ⬜ |
| Open tvtime.online links in the app | n/a | ⬜ | ⬜ | ⬜ |
| Open streaming apps (Where to watch) | ✅ | ✅ | ✅ | ⬜ |
| Google TV "Watch Next" row | n/a | n/a | ⬜ | n/a |
| Trivia Party: join on phone (/play) | ✅ | ⬜ (Explore links to the website) | n/a | ⬜ |
| Trivia Party: host on TV (/party) | ✅ | ⬜ | ⬜ | ⬜ |
| AI custom quiz | ✅ | ⬜ | ⬜ | ⬜ |
| TTT Plus labels | ✅ | ⬜ | ⬜ | ⬜ |
| What's new popup | ✅ | ⬜ | ⬜ | ⬜ |
| Import (Netflix/TV Time CSV) | ✅ | n/a (web) | n/a | n/a |
| Account deletion, privacy, terms | ✅ | ⬜ (link out) | ⬜ | ⬜ |
| Feedback | ✅ | ⬜ | ⬜ | ⬜ |
| Analytics (page views, features) | ✅ | ⬜ | ⬜ | ⬜ |
