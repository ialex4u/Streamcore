# StreamCore

StreamCore is an Android streaming app built with Kotlin and Jetpack Compose.
It runs on an AnyFilm-based engine and plays movies, series, anime, live TV, and
music through Media3 ExoPlayer. It supports Google Cast, offline downloads,
watch history, bookmarks, and new-release notifications.

StreamCore does not host or provide any media. Use only content you have the
legal right to stream or download.

## Features

- OLED dark Compose UI with a gold `#E5B94C` accent on an obsidian `#08090C` base.
- Five tabs: **Home**, **Find**, **Live TV**, **Downloads**, and **Me**.
- Providers for **AniFam** (anime), **Castle** (movies and series), and **Music**.
- Media3 ExoPlayer player:
  - Adaptive HLS, DASH, and direct MP4 playback.
  - Custom request headers and referer per stream link.
  - `.srt`, `.vtt`, `.ass`, and `.ssa` subtitles with font size and color settings.
  - Audio and subtitle track selection, playback speed, and `Fit`/`Fill`/`Zoom` resize.
  - Brightness and volume swipes, double-tap seek, lock mode, and auto-hiding controls.
  - Source switching that keeps the current timestamp.
  - Wait-history saving with resume below 90% watched and next/previous episode controls.
  - Picture-in-picture and an expandable episode list.
- Google Cast support through a foreground cast service.
- Offline downloads (direct MP4 and HLS) with live progress. Completed files show
  under **Downloads** and play offline.
- Live TV player with a channel guide.
- Music player with its own Home, Search, and Library views.
- Room database for library data, watch history, and bookmarks.
- DataStore settings for quality, seek step, subtitles, accent theme, and more.

## StreamCore Account (Supabase Auth)

StreamCore uses Supabase Auth with email and password.

- On first launch, the app shows a **Sign In / Sign Up** screen with a
  **Skip / Continue as Guest** option.
- You can also sign in or sign up later from the **Me** tab.
- The session is saved on the device. After sign-in, the **Me** tab shows your
  display name and email.
- Sign-up asks for a display name, email, and password. Errors appear in plain
  text, for example when the email is already in use or the password is wrong.

## 12-Hour Unlock Gate (Monetag)

AniFam, Castle, and Music unlock through a sponsor page.

- When the app needs an unlock, it opens the sponsor page in your browser for
  **13 seconds**, then returns to StreamCore.
- The dialog says:
  "Unlock Castle & AniFam — Support StreamCore by staying on our sponsor's page
  for at least 13 seconds in your browser to unlock 12 hours of unlimited
  streaming & downloads!"
- After the timer, you see "Thank you for supporting StreamCore" and get 12 hours
  of access.
- The sponsor link is a Monetag Direct Link. If the browser blocks pop-ups, open
  the page in a normal browser tab.

## New-Release Notifications

- Notifications use the channel **StreamCore New Releases**, a gold accent, and
  the StreamCore small icon. The large icon is the poster, or the StreamCore logo
  when no poster is available.
- Tap a notification to open the title's detail screen.
- Turn release alerts on or off in **Me**. On Android 13 and newer, the app asks
  for the notification permission the first time you turn alerts on.
- A WorkManager job checks for new releases in the background. The app does not
  use OneSignal or Firebase Cloud Messaging.

## Updates

- **Check for Updates** reads the latest release from
  `https://api.github.com/repos/ialex4u/Streamcore/releases/latest`.
- When a newer version exists, the app shows the release notes and offers the
  APK asset or the releases page:
  `https://github.com/ialex4u/Streamcore/releases`.
- The app also checks for updates in the background and can show a release
  notice.

## App Icon

The launcher icon is a custom adaptive icon: an obsidian background with a gold
`SC` monogram and a play accent. A monochrome layer is included for themed icons
on Android 13 and newer.

## Configuration

All keys and links are in one file:

`app/src/main/java/com/streamcore/app/AppConfig.kt`

It holds:

- `SUPABASE_URL` and `SUPABASE_ANON_KEY` for Supabase Auth.
- `SPONSOR_DIRECT_LINK_URL` for the Monetag Direct Link.
- `SUPPORT_SECONDS` (13) for the sponsor timer.
- `UPDATE_API_URL` and `RELEASES_URL` for update checks.

Change these values there to rotate keys or links.

## Requirements

- JDK 17
- Android SDK Platform 36 and matching Build Tools
- Gradle 8.10.2 (the wrapper is included)

The app has `minSdk` 26 and `targetSdk` 36.

## Build the APK with GitHub Actions

1. Push this project to a GitHub repository on the `main` branch.
2. Open the repository on GitHub and go to the **Actions** tab.
3. Select **Build Debug and Release APKs** and click **Run workflow** (or push a
   commit to `main`).
4. Wait for the workflow to finish. It runs `./gradlew assembleDebug assembleRelease`.
5. Download the `streamcore-debug-apk` artifact (`app-debug.apk`) or the
   `streamcore-release-apk` artifact (`app-release.apk`, minified with R8).
   If the optional `RELEASE_KEYSTORE_BASE64` secret is missing, the release APK
   uses the debug signing key.
6. Copy the APK to an Android device and install it. Allow installs from unknown
   browsers or file managers when Android asks.

The workflow file is at `.github/workflows/build-apk.yml`.

## Build Locally

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug
./gradlew assembleRelease
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
The minified release APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Project Structure

```
app/src/main/java/com/streamcore/app/
  AppConfig.kt                Central keys, links, and timers
  StreamCoreApp.kt            Application setup and shared services
  MainActivity.kt             Single activity for Compose navigation
  cast/                       Google Cast foreground service
  data/                       Auth, network, Room, DataStore, models, repositories
  download/                   Direct and HLS download engines
  music/                      Music data layer
  worker/                     Release notifications and update checks
  ui/components/              Shared Compose components
  ui/music/                   Music player screens
  ui/player/                  ExoPlayer screen and player ViewModel
  ui/screens/                 Home, Find, Live TV, Downloads, Me, Auth, Details
  ui/theme/                   OLED dark theme
  ui/viewmodel/               App view models
  util/                       Notification helper and utilities
sample-repo/                  Example files from an earlier version
.github/workflows/            GitHub Actions APK build
```

## Downloads and Offline Playback

- On the **Details** screen, tap **Download** to save a stream for the title.
- Downloads are saved in a `StreamCore` folder in the app's external Downloads
  folder and show under **Downloads** with live progress.
- Tap a completed download to play it offline.
- Tap the trash icon to cancel or remove a download.
- Files downloaded by older versions in an `AnyFilm` folder are not found.

## Sample Files

The `sample-repo/` folder holds example `repo.json`, `plugins.json`, and add-on
scripts from an earlier version. The current AnyFilm-based engine does not load
these add-ons.

## Notes

- The release build uses R8 shrinking, resource shrinking, class repackaging,
  and debug log stripping. It is signed with the debug key unless a release
  keystore is supplied through the `RELEASE_KEYSTORE` environment variables.
- Cleartext HTTP is disabled outside `localhost` and `127.0.0.1` by
  `res/xml/network_security_config.xml`. Only system CAs are trusted, so
  user-installed proxy certificates are rejected.
- The shared `OkHttpClient` uses Cloudflare DNS-over-HTTPS (`1.1.1.1` and
  `1.0.0.1` bootstrap) with a system-DNS fallback.
- Keys in `AppConfig.kt` are compiled into the APK. The Supabase key is a public
  anon key, so protect your project with Supabase Row Level Security rules.
- Do not commit personal access tokens or signing keys to this repository.
- Legal: StreamCore does not host media. Keep the app and its add-ons within the
  laws of your country.
