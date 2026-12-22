# Building and publishing the native TTT apps

Two native apps share one backend (Supabase + the tvtime.online API routes):

| App | Folder | Language | Who builds it |
|---|---|---|---|
| Android phone + Android TV | `native/android` | Kotlin, Jetpack Compose | Owner (Windows works) |
| iPhone | `native/ios` | Swift, SwiftUI | A Mac with Xcode (the friend with the Apple Developer account) |

Feature status for every platform: [feature-parity.md](feature-parity.md).

Secrets are never in git. The owner hands them over privately (not by chat or email):
`.env.local` (repo root), `GoogleService-Info.plist` (iOS Firebase), the APNs key `.p8`.

---

## iPhone app (for the friend with the Mac)

### What you need once

- A Mac with **Xcode 16 or newer** (App Store) and Homebrew (`brew.sh`).
- The Apple Developer account (Team ID: Apple Developer → Membership details).
- From the owner: the repo access, `.env.local`, and `GoogleService-Info.plist`.

### 1. Apple Developer portal (one time)

1. **Certificates, Identifiers & Profiles → Identifiers → +** → App IDs → App.
   - Bundle ID: **`online.tvtime.app`** (explicit).
   - Capabilities: **Sign in with Apple**, **Push Notifications**, **Associated Domains**.
2. **Keys → +**: name "TTT push", tick **Apple Push Notifications service (APNs)**, download the `.p8`
   (only downloadable once). Note the **Key ID**. Send the `.p8` + Key ID + Team ID to the owner privately.
3. **App Store Connect → Apps → + New App**: iOS, name "TTT", bundle ID `online.tvtime.app`, SKU `ttt-ios`.

### 2. Owner's one-time setup (dashboards)

- **Firebase console** (project `tvtimeonline-6aaf2`) → Project settings → General → Add app → iOS,
  bundle ID `online.tvtime.app` → download `GoogleService-Info.plist`.
  Then Cloud Messaging tab → Apple app configuration → upload the `.p8` with Key ID and Team ID.
- **Supabase** → Authentication → Providers → **Apple**: enable, Client IDs = `online.tvtime.app`.
  Authentication → URL configuration → Redirect URLs: add **`tttapp://login-callback`** (Google sign-in returns there).
- **Vercel** → Environment variables: `APPLE_TEAM_ID` = the Team ID, then redeploy.
  Check `https://tvtime.online/.well-known/apple-app-site-association` lists `<TEAMID>.online.tvtime.app`.

### 3. Build and run on your iPhone

```sh
git clone <repo-url> TTT && cd TTT
# put the owner's .env.local in the repo root, and GoogleService-Info.plist in native/ios/TTT/
brew install xcodegen
cd native/ios
sh scripts/make-config.sh <TEAM_ID>     # writes Config/Config.xcconfig and generates TTT.xcodeproj
open TTT.xcodeproj
```

In Xcode:
1. Wait for Swift packages (Supabase, Firebase) to download.
2. Target **TTT → Signing & Capabilities**: Team = the developer account, "Automatically manage signing" on.
3. Plug in an iPhone (or choose a simulator) → **Run** (⌘R).

If the build fails, copy the first red error from the Issue navigator and send it to the owner.

### 4. Test before submitting (10 minutes)

Use the test account from the owner (not your personal account):

- [ ] Sign in with email; sign out; Sign in with Apple; Continue with Google.
- [ ] Home shows Up next / Movies / Trending; pull down refreshes.
- [ ] Open a show → **Watched** on Up next → the emotion sheet appears → pick one.
- [ ] Mark an earlier episode → "Mark earlier episodes too?" appears.
- [ ] Where to watch → change country → providers change; tap one → the streaming app opens.
- [ ] Heart (favourite), rate with stars + Save review; they show on Profile.
- [ ] Upcoming tab loads. Profile shows stats, streak, badges; **Share** opens the share sheet.
- [ ] Profile → Push notifications on → allow → **Send test notification** → it arrives (real iPhone only).
- [ ] Explore → Trivia Party → join a game hosted on tvtime.online/party with the 4-letter code.
- [ ] Open `https://tvtime.online/shows/1399` in Notes/Messages → it opens the app (after step 2's AASA check).

### 5. Release to the App Store

1. Bump the version in `native/ios/project.yml` (`MARKETING_VERSION`, and `CURRENT_PROJECT_VERSION` +1 every upload), run `xcodegen`.
2. Nothing to change for push: Xcode sets `aps-environment` to production when it exports for the App Store.
3. Xcode → **Product → Archive** → Distribute App → **App Store Connect** → Upload.
4. App Store Connect → the build appears under TestFlight after processing (~15 min). Optional: test via TestFlight.
5. App Store tab → fill in: screenshots (6.7" and 6.5"), description, keywords, support URL `https://tvtime.online/contact`,
   privacy policy `https://tvtime.online/privacy`, age rating, **App Privacy** (email, user ID, usage data; no tracking).
6. **Sign-in for review**: give the reviewer the test account (email + password) in App Review Information.
7. Submit for review. Apple usually answers within 1–2 days.

Notes for review: the app offers Sign in with Apple next to Google (guideline 4.8), account deletion is under
Profile → Delete my account (5.1.1(v)), and there are no in-app purchases (TTT Plus is free during launch).

---

## Android phone + TV (owner)

1. Bump `versionCode` / `versionName` in `native/android/app/build.gradle.kts`.
2. Signing files in `android/` (git-ignored, same upload key as the Capacitor app): `upload-keystore.jks` + `keystore.properties`.
   `app/google-services.json` in `native/android/app/`.
3. `cd native/android && ./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`.
4. Upload with `node scripts/play_publish.js release <notes.txt>` (point it at the native .aab) or Play Console.
