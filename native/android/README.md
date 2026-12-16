# TTT native Android (phone + Android TV)

Kotlin + Jetpack Compose. One APK, package `online.tvtime.app`: phones get the phone UI, Android TV
gets the 10-foot UI (`ui/tv`). Same backend as the website (Supabase + tvtime.online API routes).
It replaces the Capacitor app in `/android` once it reaches feature parity (see `docs/feature-parity.md`).

## Build and run

Needs JDK 17+ and the Android SDK (platform 37). Android Studio works, or the command line:

```sh
cd native/android
./gradlew assembleDebug                 # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug                  # onto a connected phone / emulator / TV (adb)
./gradlew bundleRelease                 # Play bundle, signed with android/keystore.properties
```

`local.properties` (git-ignored) points at the SDK: `sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk`.

## Config

Read at build time from the repo's `.env.local` (or Gradle properties / env vars of the same name):

| Name | What |
|---|---|
| `NEXT_PUBLIC_SUPABASE_URL`, `NEXT_PUBLIC_SUPABASE_ANON_KEY` | Same as the website (public, RLS-protected) |
| `GOOGLE_WEB_CLIENT_ID` | Optional. Web OAuth client id of the Supabase Google provider. Set = native Google account picker; empty = Google sign-in in the browser |

For the native picker, Google Cloud also needs an **Android** OAuth client for `online.tvtime.app`
with the SHA-1 of the debug key, the upload key and the Play app-signing key.
Registered (Google Cloud project 472974536308, one Android client each, 2026-12-15):

| Key | SHA-1 |
|---|---|
| Play app signing (current, classical) | `E0:C1:10:99:86:F3:7A:F3:16:D7:33:0B:8D:E7:02:FD:5E:80:B0:2D` |
| Play app signing (previous, from 5 Oct 2026) | `00:61:EC:48:B2:8E:9F:E5:9F:72:CE:3B:DF:83:F0:16:47:EA:E4:53` |
| Upload key | `36:83:FD:1D:35:07:8A:5B:8C:A1:E1:04:05:63:A9:DC:E4:90:4F:47` |
| Debug key (Kashi's PC) | `71:3E:74:9E:44:61:C0:7E:23:BE:89:C3:8E:CA:45:D6:34:1D:23:98` |

A new machine's debug key needs its own Android client (`keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android`).

## Layout

- `data/Backend.kt`: Supabase client + `api()` / `tmdb()` for tvtime.online routes. Keep rules on the server.
- `data/AuthRepo.kt`, `data/LibraryRepo.kt`: sign-in flows and the user's library.
- `ui/AppViewModel.kt`: session + home state, shared by phone and TV.
- `ui/phone/*`, `ui/tv/*`: platform screens. `ui/Theme.kt`: TTT colours (same as the web).

## Testing on TV

Create an Android TV emulator (Device Manager → TV → 1080p) or `adb connect <tv-ip>` with developer
mode on, then `./gradlew installDebug`. Navigate with the D-pad only.
