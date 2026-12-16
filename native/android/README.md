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

## Layout

- `data/Backend.kt`: Supabase client + `api()` / `tmdb()` for tvtime.online routes. Keep rules on the server.
- `data/AuthRepo.kt`, `data/LibraryRepo.kt`: sign-in flows and the user's library.
- `ui/AppViewModel.kt`: session + home state, shared by phone and TV.
- `ui/phone/*`, `ui/tv/*`: platform screens. `ui/Theme.kt`: TTT colours (same as the web).

## Testing on TV

Create an Android TV emulator (Device Manager → TV → 1080p) or `adb connect <tv-ip>` with developer
mode on, then `./gradlew installDebug`. Navigate with the D-pad only.
