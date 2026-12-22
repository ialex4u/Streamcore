# StreamCore

StreamCore is an Android streaming app built with Kotlin and Jetpack Compose.
It runs on the native StreamCore engine. It plays movies, series, anime, live TV,
and music through Media3 ExoPlayer. It also supports Google Cast, offline
downloads, watch history, bookmarks, and release notifications.

StreamCore does not host or provide any media. Use only content you have the
legal right to stream or download.

## Features

- OLED dark Compose UI on an obsidian `#08090C` base.
- Four accent themes: Cinematic Gold (default), Obsidian Crimson, Neon Emerald,
  and Cobalt Blue.
- Five tabs: **Home**, **Find**, **Live TV**, **Downloads**, and **Me**.
- Provider picker with **MovieBox**, **AniFam**, **Castle**, and **Music**.
  MovieBox is the default provider.
- MovieBox home feed with **Explore by platform** (OTT hub), **Continue
  watching**, **Trending**, and **From your list**.
- AniFam **Watch Together** (W2G) rooms: browse public rooms, join with a
  12-character room code, or create your own room from the player.
- Media3 ExoPlayer player:
  - Adaptive HLS, DASH, and direct MP4 playback.
  - Cast to TV, subtitles, playback speed, video quality, and episode list.
  - Skip Intro button and next-episode button timing.
  - Brightness and volume swipes, double-tap seek, lock mode, and resize modes.
  - Picture-in-picture mode when you leave the app.
  - Resume with saved watch progress.
- Live TV with country and category filters, a channel guide, and a built-in
  player.
- Music player with Home, Search, and Your Library views, liked songs,
  playlists, and background playback.
- Offline downloads for direct MP4 and HLS streams, with live progress, pause
  and resume, and an offline player.
- Room database for watch history, bookmarks, and library data.
- Settings for downloads, player behavior, and DNS over HTTPS.
- A 12-hour pass that unlocks paid providers through a sponsor page.
- Release alerts and update checks with no Firebase or OneSignal.

## Requirements

- JDK 17
- Android SDK Platform 36 and matching Build Tools
- Gradle 8.10.2 (the wrapper is included)

The app has `minSdk` 26 and `targetSdk` 36. The module uses compile SDK 36,
AGP 8.8.2, and Kotlin 2.2.10.

## Providers

Open **Me → Manage Providers** (or the provider card in **Settings**) to switch
the catalogue source.

| Provider | What it shows | Unlock |
| --- | --- | --- |
| MovieBox | Movies, series, and the OTT hub | Free |
| AniFam | Anime, Watch Together rooms | Needs the 12-hour pass |
| Castle | Movies and series, Live TV sources | Needs the 12-hour pass |
| Music | Songs and playlists | Needs the 12-hour pass |

Notes:

- MovieBox talks to `api6.aoneroom.com` through the in-app router and a local
  helper server on port `3000` for stream proxying.
- The MX Player provider code is still in the project, but the app hides it and
  maps it back to MovieBox.
- Live TV channels come from several public sources and are cached on disk per
  country.

## StreamCore Account (Supabase Auth)

StreamCore uses Supabase Auth with email and password.

- On first launch, the app shows a **Sign In / Sign Up** screen. You can skip it
  and continue as a guest.
- You can also sign in or sign up later from the **Me** tab.
- The session is saved on the device. After sign-in, the **Me** tab shows your
  display name and email address.
- Sign-up asks for a display name, email, and password. Errors appear in plain
  text, for example when the email is already in use or the password is wrong.
- The Supabase SDK is `supabase-kt` (`com.streamcore.app.data.auth.SupabaseAuthManager`).

## 12-Hour Unlock Pass (Monetag)

AniFam, Castle, and Music need an unlock pass. MovieBox does not.

- When you pick a locked provider or a locked Music feature, the app opens the
  sponsor page in your browser for **13 seconds**.
- The dialog says:
  "Unlock Castle & AniFam — Support StreamCore by staying on our sponsor's page
  for at least 13 seconds in your browser to unlock 12 hours of unlimited
  streaming & downloads!"
- After the timer, the app shows a thank-you message and unlocks 12 hours of
  access.
- The sponsor link is a Monetag Direct Link. If the browser blocks pop-ups, open
  the page in a normal browser tab.
- The pass end time is saved on the device. **Settings → About & Community**
  shows the remaining time.

## Library and Me Tab

The **Me** tab is the home for your account and library.

- **Account card**: shows your name and email, or **Guest** with a **Sign In /
  Sign Up** button. It has a **Sign out** button after sign-in.
- **New release alerts**: a switch for release notifications. On Android 13 and
  newer, the app asks for the notification permission when you turn it on.
- **My Watchlist**: saved titles. Tap **+** on a hero title to save it.
- **Watch History**: titles you played, with saved progress and resume.
- **Accent theme**: picks one of the four accent colors for the whole app.
- **Region**: sets the locale used by feeds and search.
- **Stream engine** and **Download engine** cards: switch providers, set
  parallel downloads, and set connections per download.
- **Manage Categories**: add or remove Home feed tabs.
- **All settings**: opens the full settings screen.

## Settings

The full settings screen is grouped into sections.

- **Media Library**: Watch History and My Watchlist.
- **Preferences**:
  - **Manage Providers**: pick a provider and unlock it when needed.
  - **Watch Together (W2G)** (AniFam only): public rooms, join by code, or create
    a room.
  - **Manage Categories**: control the Home feed tabs.
  - **Download Preferences**: parallel downloads, concurrent connections, and
    download location.
  - **Player Preferences**: Skip Intro button and next-episode button timing.
- **Network**:
  - **DNS over HTTPS**: choose Off, Cloudflare (default), Google, AdGuard,
    Quad9, or a custom `https://` URL. A speed test is included.
- **About & Community**:
  - **Check for Updates**: reads the latest GitHub release.
  - **12h Pass (Free)**: shows the pass state and remaining time.
  - **Watch Together**: public live rooms and room code join.

## Player

- Uses Media3 ExoPlayer with HLS, DASH, and direct MP4 support.
- Stream menu shows **Cast to TV**, **Subtitles**, **Playback Speed**, **Video
  Quality**, and **Episodes List**.
- Subtitles load from the stream or from OpenSubtitles.
- Playback controls: speed, resize mode (`Fit`, `Fill`, `Zoom`), lock mode,
  brightness and volume swipes, and double-tap seek.
- The **Skip Intro** button and the next-episode button follow the player
  preferences.
- Google Cast uses a foreground cast service and a local helper proxy. Android
  finds the phone on the local network to send the cast stream.
- Picture-in-picture starts when you leave the app during playback.
- Watch progress is saved. A title resumes from the saved position until it is
  95% watched.
- For AniFam titles, the player can create, join, or rejoin a Watch Together
  room.

## Live TV

- **Live TV** tab has a searchable channel list with category chips.
- You can pick a country; the app caches that country's channel list on disk.
- Channels play in the built-in ExoPlayer screen with the same overlay controls.
- Some channels use ClearKey DASH. The app prepares the ClearKey database in the
  background so the first channel starts faster.

## Music

- Choose **Music** as the provider to open the Music view.
- The Music view has three tabs: **Home**, **Search**, and **Your Library**.
- Music sources: **YouTube Music**, **JioSaavn**, **Gaana**, and **KaraMoe**.
  Switch the source from the provider sheet inside Music.
- **Your Library** has **Liked Songs** and your own playlists. You can create,
  rename, and delete playlists.
- Playback runs in a media session service (`MusicPlaybackService`), so music
  keeps playing in the background and shows on the lock screen and notification
  shade.

## Downloads

- On the **Details** screen, tap **Download** to save a movie or an episode.
- Downloads are saved in the `StreamCore` folder inside the public **Movies**
  folder when the app has write access. If not, the app uses its own external
  or internal folder.
- The **Downloads** tab shows active and completed downloads with live progress.
- Tap a completed download to play it offline.
- You can pause, resume, cancel, share, save all parts of a show, or delete
  downloads.
- Download size and connection count are set in **Download Preferences**.
- A direct-download engine handles MP4 files and a segmented HLS engine handles
  HLS streams. Both keep checkpoint data for resume.

## Notifications and Updates

- Notification channels:
  - **StreamCore New Releases** for new and trending titles.
  - **StreamCore App Updates** for new app versions.
- The small icon is the StreamCore icon. The large icon is the poster, or the
  StreamCore logo when no poster is available.
- Tap a notification to open the title's detail screen.
- Turn release alerts on or off in **Me**.
- A WorkManager job checks in the background every 15 to 30 minutes when the
  device has a network. The app also runs a check when the screen turns on and
  sets an alarm every 2 hours. It does not use Firebase Cloud Messaging or
  OneSignal.
- **Check for Updates** reads the latest release from
  `https://api.github.com/repos/ialex4u/Streamcore/releases/latest`.
- When a newer version exists, the app shows the release notes and offers the
  APK asset or the releases page:
  `https://github.com/ialex4u/Streamcore/releases`.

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

## Build the APK with GitHub Actions

1. Push this project to a GitHub repository on the `main` branch.
2. Open the repository on GitHub and go to the **Actions** tab.
3. Select **Build Debug and Release APKs** and click **Run workflow** (or push a
   commit to `main`).
4. Wait for the workflow to finish. It runs
   `./gradlew assembleDebug assembleRelease --stacktrace --no-daemon`.
5. Download the `streamcore-debug-apk` artifact (`app-debug.apk`) or the
   `streamcore-release-apk` artifact (`app-release.apk`, minified with R8).
   If the optional `RELEASE_KEYSTORE_BASE64` secret is missing, the release APK
   uses the debug signing key.
6. Copy the APK to an Android device and install it. Allow installs from unknown
   browsers or file managers when Android asks.

The workflow file is at `.github/workflows/build-apk.yml`. The release keystore
secrets are `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`,
`RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`.

## Build Locally

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug
./gradlew assembleRelease
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
The minified release APK is written to
`app/build/outputs/apk/release/app-release.apk`.

## Project Structure

```
app/src/main/java/com/streamcore/app/
  AppConfig.kt                Central keys, links, and timers
  MainActivity.kt             Single activity for Compose navigation
  cast/                       Google Cast foreground service and options
  data/
    auth/                     Supabase Auth manager
    local/                    Room database, entities, and DAOs
    model/                    Movie, anime, music, and Live TV models
    network/                  Provider clients, local proxy, DoH, subtitles
    preferences/              SharedPreferences wrapper
    repository/               Movie repository for all providers
  download/                   Direct and HLS download engines, storage, jobs
  music/                      Music playback service and player controller
  ui/
    components/               Shared Compose components and unlock dialog
    music/                    Music screens and full player
    player/                   Player overlays
    screens/                  Home, Find, Details, Live TV, Downloads, Me,
                              Settings, Auth, Library, and navigation
    theme/                    Obsidian dark theme and accent colors
    viewmodel/                App, music, downloads, and player view models
  util/                       Notifications, geo location, security, subtitles,
                              image optimizer
  worker/                     Release notifications and update checks
app/src/main/res/             Icons, layouts, strings, and XML rules
sample-repo/                  Example files from an earlier version
.github/workflows/            GitHub Actions APK build
docs/screenshots/             Place for app screenshots
```

## Sample Files

The `sample-repo/` folder holds example `repo.json`, `plugins.json`, and add-on
scripts from an earlier version. The current app has no add-on or plugin loader,
so it does not load these files.

## Notes

- On start, the app runs a check for Frida and hooking tools
  (`util/SecurityGuard.kt`). If a hook is found, the app closes.
- The manifest sets `usesCleartextTraffic="true"`. The shared OkHttp clients use
  the DNS-over-HTTPS setting; Cloudflare (`1.1.1.1`) is the default. DoH can be
  changed or turned off in **Settings → Network**.
- The release build uses R8 shrinking, resource shrinking, and debug log
  stripping. It is signed with the debug key unless a release keystore is
  supplied through the `RELEASE_KEYSTORE` environment variables.
- Keys in `AppConfig.kt` are compiled into the APK. The Supabase key is a public
  anon key, so protect your project with Supabase Row Level Security rules.
- Older versions saved downloads in an `AnyFilm` folder. The current app reads
  only the `StreamCore` folder.
- Do not commit personal access tokens or signing keys to this repository.
- Legal: StreamCore does not host media. Use it within the laws of your country.
