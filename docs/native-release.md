# Building and publishing the native TTT apps

Two native apps share one backend (Supabase + the tvtime.online API routes):

| App | Folder | Language | Who builds it |
|---|---|---|---|
| Android phone + Android TV | `native/android` | Kotlin, Jetpack Compose | Owner (Windows works) |
| iPhone | `native/ios` | Swift, SwiftUI | Xcode Cloud, started from the owner's PC (`scripts/asc.js`); one Mac session to set up |

Feature status for every platform: [feature-parity.md](feature-parity.md).

Secrets are never in git. The owner hands them over privately (not by chat or email):
`.env.local` (repo root), `GoogleService-Info.plist` (iOS Firebase), the APNs `.p8` and the App Store Connect API `.p8`.

---

## iPhone app

iOS builds run on **Xcode Cloud** (Apple's Macs, 25 free compute hours a month; one build is about 10-20 min).
After one Mac session to create the workflow, the owner's PC starts builds, reads errors and ships to TestFlight
and the App Store with `node scripts/asc.js` (App Store Connect API). Nobody needs the Mac again.

### A. Owner: Apple accounts (any computer, signed in to the developer account, about 20 min)

1. **developer.apple.com → Certificates, Identifiers & Profiles → Identifiers → +** → App IDs → App.
   - Description `TTT`, Bundle ID **`online.tvtime.app`** (Explicit).
   - Capabilities: tick **Sign in with Apple**, **Push Notifications**, **Associated Domains**. Continue → Register.
2. **Keys → +**: name `TTT push`, tick **Apple Push Notifications service (APNs)** → Continue → Register →
   **Download** the `.p8` (only once). Note the **Key ID**.
3. **Membership details**: note the **Team ID** (10 characters).
4. **appstoreconnect.apple.com → Apps → + → New App**: iOS, name `TTT`, language English (U.S.),
   bundle ID `online.tvtime.app`, SKU `ttt-ios`, Full Access.
5. **Users and Access → + (invite)**: the owner's own Apple ID email, role **Admin**, so the owner can sign in
   without the friend's two-factor codes and test through TestFlight.
6. **Users and Access → Integrations → App Store Connect API → Team Keys → +** (first time: "Request Access",
   accept): name `TTT owner PC`, access **Admin** → Generate → **Download API Key** (the `.p8`, only once).
   Note the **Key ID** and the **Issuer ID** shown above the table.
7. Keep both `.p8` files private (they cannot be downloaded again): the APNs one goes to Firebase (B1),
   the API one to `~/.keys` (B4). The Team ID, Key IDs and Issuer ID are not secret.

### B. Owner: dashboards and files (Windows PC)

1. **Firebase console** (project `tvtimeonline-6aaf2`) → ⚙ Project settings → General → **Add app → iOS**:
   bundle ID `online.tvtime.app`, nickname `TTT iOS` → Register → download **`GoogleService-Info.plist`**
   (skip the remaining steps). Save it as `native/ios/TTT/GoogleService-Info.plist` (git-ignored).
   Then **Cloud Messaging** tab → Apple app configuration → APNs Authentication Key → Upload: the **APNs** `.p8`,
   its Key ID and the Team ID.
2. **Supabase** → Authentication → Sign In / Providers → **Apple**: enable; Client IDs `online.tvtime.app`; save
   (the secret key fields are only for web sign-in; leave empty).
   Authentication → URL Configuration → Redirect URLs → add **`tttapp://login-callback`**.
3. **Vercel** → tvtime project → Settings → Environment Variables: `APPLE_TEAM_ID` = Team ID (Production) → redeploy.
4. **API key for the PC**: save the **API** `.p8` as `C:\Users\<you>\.keys\AuthKey_<KEYID>.p8`;
   add `ASC_KEY_ID` and `ASC_ISSUER_ID` to `.env.local`. Check: `node scripts/asc.js products`
   (says "No Xcode Cloud product yet" until step C).

### C. Friend: the one Mac session (about 30 min, with the owner on a call)

Needs: a Mac with **Xcode 16+**, Homebrew (`brew.sh`), write access to the GitHub repo
(owner: GitHub → repo → Settings → Collaborators → add the friend), and from the owner `.env.local`
and `GoogleService-Info.plist`.

```sh
git clone <repo-url> TTT && cd TTT
# put .env.local in the repo root and GoogleService-Info.plist in native/ios/TTT/
brew install xcodegen
cd native/ios
sh scripts/make-config.sh <TEAM_ID>     # writes Config/Config.xcconfig, generates TTT.xcodeproj
open TTT.xcodeproj
```

1. Wait until Xcode finishes "Resolving packages" (Supabase, Firebase; a few minutes).
2. Target **TTT → Signing & Capabilities**: Team = the developer account; "Automatically manage signing" on.
3. Optional: pick an iPhone simulator and **Run** (⌘R). If it fails, send the first red error to the owner;
   the workflow can still be set up and the owner fixes the code from the PC.
4. Commit the generated project (Xcode Cloud needs it, including `Package.resolved`):
   ```sh
   cd ../.. && git add native/ios/TTT.xcodeproj native/ios/TTT/Info.plist native/ios/TTT/TTT.entitlements
   git commit -m "chore(ios): add generated Xcode project for Xcode Cloud" && git push
   ```
   (`git status` must not list `Config.xcconfig` or `GoogleService-Info.plist`; both are git-ignored.)
5. Xcode → **Integrate → Create Workflow…** (or Report navigator ⌘9 → Cloud → Get Started) → product **TTT** →
   **Grant access** to the GitHub repo (installs the Xcode Cloud GitHub app; choose only this repo).
6. Edit the workflow before saving:
   - **General**: name `TTT iOS`.
   - **Environment**: Xcode = Latest Release, macOS = Latest Release. Environment variables
     (copy values from `.env.local` and `Config/Config.xcconfig`):
     - `TTT_SUPABASE_URL` = value of `NEXT_PUBLIC_SUPABASE_URL`
     - `TTT_SUPABASE_ANON_KEY` = value of `NEXT_PUBLIC_SUPABASE_ANON_KEY`
     - `TTT_APPLE_TEAM_ID` = Team ID
     - `GOOGLE_SERVICE_INFO_B64` = output of `base64 -i TTT/GoogleService-Info.plist | pbcopy` (paste), tick **Secret**
   - **Start Conditions**: delete the default "Branch Changes on main" and add **Branch Changes**, custom branch
     **`ios-release`** (builds only when the owner asks; saves compute hours).
   - **Actions**: keep one **Archive - iOS**, Deployment Preparation **TestFlight and App Store**.
   - **Post-Actions**: **TestFlight Internal Testing** → group (create `Team`; add the owner and friend as testers).
7. Save → **Start Build** → branch `main`. The owner watches it from the PC with `node scripts/asc.js wait`.

That's it for the Mac. From now on the owner's PC does:

```sh
node scripts/asc.js build main      # start a build (or push to the ios-release branch)
node scripts/asc.js wait            # wait, then print each step and every error as file:line
node scripts/asc.js testflight      # see the upload; install it with the TestFlight app on an iPhone
```

### D. Test on an iPhone (TestFlight, 10 minutes)

Install **TestFlight** from the App Store, accept the invite, install TTT. Use the test account:

- [ ] Sign in with email; sign out; Sign in with Apple; Continue with Google.
- [ ] Home shows Up next / Movies / Trending; pull down refreshes.
- [ ] Open a show → **Watched** on Up next → the emotion sheet appears → pick one.
- [ ] Mark an earlier episode → "Mark earlier episodes too?" appears.
- [ ] Where to watch → change country → providers change; tap one → the streaming app opens.
- [ ] Heart (favourite), rate with stars + Save review; they show on Profile.
- [ ] Upcoming tab loads. Profile shows stats, streak, badges; **Share** opens the share sheet.
- [ ] Profile → Push notifications on → allow → **Send test notification** → it arrives.
- [ ] Explore → Trivia Party → join a game hosted on tvtime.online/party with the 4-letter code.
- [ ] Tap a `https://tvtime.online/shows/1399` link in Notes or Messages → it opens the app.

### E. Release to the App Store

1. Bump `MARKETING_VERSION` in `native/ios/project.yml` (the build number is set by Xcode Cloud).
2. Build as above; the build appears in TestFlight.
3. App Store Connect → TTT → App Store tab (first time): screenshots (6.9" iPhone), description, keywords,
   support URL `https://tvtime.online/contact`, privacy policy `https://tvtime.online/privacy`, age rating,
   **App Privacy** (email address, user ID, product interaction; linked to the user; no tracking).
4. **App Review Information**: sign-in required → give the test account's email and password.
5. Choose the build → **Add for Review** → Submit. Apple usually answers within 1-2 days.

Review notes: Sign in with Apple sits next to Google (guideline 4.8); account deletion is in
Profile → Delete my account (5.1.1(v)); no in-app purchases (TTT Plus is free during launch).

---

## Android phone + TV (owner)

1. Bump `versionCode` / `versionName` in `native/android/app/build.gradle.kts`.
2. Signing files in `android/` (git-ignored, same upload key as the Capacitor app): `upload-keystore.jks` + `keystore.properties`.
   `app/google-services.json` in `native/android/app/`.
3. `cd native/android && ./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`.
4. Upload with `node scripts/play_publish.js release <notes.txt>` (point it at the native .aab) or Play Console.
