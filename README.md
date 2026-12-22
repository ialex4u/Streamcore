# StreamCore

StreamCore is a free Android streaming app built with Kotlin and Jetpack
Compose. It runs on the native StreamCore engine and plays movies, series,
anime, live TV, and music through Media3 ExoPlayer. It also has Google Cast,
offline downloads, watch history, watchlists, and release notifications.

Built by **ialex4u (Syed Kazeem Uddin / StreamCore by ialex4u)**.

StreamCore does not host or provide any media. Use only content you have the
legal right to stream or download.

## Download

Get the latest APK from the
[Releases page](https://github.com/ialex4u/Streamcore/releases/latest).

| Item | Value |
| --- | --- |
| Latest release | v1.0.0 |
| APK file | `app-release.apk` (about 8.7 MB) |
| Package name | `com.streamcore.app` |
| App version | 1.0.0 |
| Android version | Android 8.0 (API 26) and newer |

How to install:

1. Open the Releases page on your Android device.
2. Download `app-release.apk`.
3. Open the file. If Android asks, allow installs from your browser or file
   manager.
4. Open StreamCore. Sign in, sign up, or tap **Skip / Continue as Guest**.

The release APK uses a debug signing key when no release keystore is set up.

## Screenshots

<!--
Add real app screenshots as PNG files in `docs/screenshots/`, then remove the
comment marks around this table.

| Home | Find | Details |
| --- | --- | --- |
| ![Home](docs/screenshots/home.png) | ![Find](docs/screenshots/find.png) | ![Details](docs/screenshots/details.png) |

| Player | Live TV | Me |
| --- | --- | --- |
| ![Player](docs/screenshots/player.png) | ![Live TV](docs/screenshots/livetv.png) | ![Me](docs/screenshots/me.png) |

| Downloads | Sign In | Music |
| --- | --- | --- |
| ![Downloads](docs/screenshots/downloads.png) | ![Sign In](docs/screenshots/signin.png) | ![Music](docs/screenshots/music.png) |
-->

## Features

- OLED dark Compose UI on an obsidian base.
- Four accent themes: Cinematic Gold (default), Obsidian Crimson, Neon Emerald,
  and Cobalt Blue.
- Five tabs: **Home**, **Find**, **Live TV**, **Downloads**, and **Me**.
- Provider picker with **MovieBox**, **AniFam**, **Castle**, and **Music**.
  MovieBox is the default and free provider.
- OTT hub inside MovieBox: open platform catalogues such as Netflix, Prime
  Video, JioHotstar, Disney+ Hotstar, PikaShow, MX Player, Apple TV+, HBO,
  Sony LIV, ZEE5, and Crunchyroll straight from the Home feed.
- Media3 ExoPlayer player with HLS, DASH, and direct MP4 playback.
- Google Cast to TV, subtitles, playback speed, video quality, episode list,
  Skip Intro, and next-episode timing.
- Live TV with country and category filters and a built-in player.
- Music player with Home, Search, and Your Library views, liked songs,
  playlists, and background playback.
- Offline downloads for MP4 and HLS streams, with pause, resume, and an
  offline player.
- Room database for watch history, bookmarks, and library data.
- Settings for downloads, player behavior, and DNS over HTTPS.
- A 12-hour pass that unlocks AniFam, Castle, and Music through a sponsor page.
- Release alerts and update checks with no Firebase or OneSignal.

## Tabs and Screens

### Home

- Shows the feed for the active provider.
- For MovieBox, the feed shows **Explore by platform**, **Continue watching**,
  **Trending in <region>**, category rows, and **From your list**.
- **Explore by platform** opens OTT catalogues in place. PikaShow series load
  from their own catalogue inside the hub.
- The **Customize** action on the trending row opens **Manage Categories**.
- Tap a title to open its **Details** screen. From there you can play, save
  it to the watchlist, or download.
- The **Details** screen has **Download Movie** for films and a download icon
  for each episode of a show.

### Find

- Search titles for the active provider.
- Filter results by region, sort order, and cast and crew.
- Results show as a poster grid. A reset button clears the filters.

### Live TV

- The **Live TV** tab has a searchable channel list with category chips,
  starting with **All**.
- Pick a country from the country picker. The app caches that country's
  channel list on disk.
- Channels play in the built-in ExoPlayer screen with the same overlay
  controls as the main player.
- Some channels use ClearKey DASH. The app prepares the ClearKey database in
  the background so the first channel starts faster.

### Downloads

- Shows active and completed downloads with live progress.
- Tap a completed download to play it offline.
- You can pause, resume, cancel, share, save all parts of a show, or delete
  downloads.

### Me

- **Header**: "Me — Library, look and downloads".
- **Account card**: shows your name and email, or **Guest** with a **Sign In /
  Sign Up** button. It has a **Sign out** button after sign-in.
- **New release alerts**: a switch for release notifications. On Android 13
  and newer, the app asks for the notification permission when you turn it on.
- **My Watchlist**: saved titles. Tap **+** on a hero title to save it.
- **Watch History**: titles you played, with saved progress and resume.
- **Accent theme**: picks one of the four accent colors for the whole app.
- **Region**: India, United States, United Kingdom, Indonesia, or Global.
  Feeds and search follow this locale.
- **Stream engine**: provider chips to switch the catalogue source.
- **Download engine**: sliders for **Connections per download** (1 to 32) and
  **Parallel downloads**.
- **All settings**: opens the full settings screen.

## Providers

Switch the catalogue source from the **Stream engine** card in **Me**, or from
**Settings → Manage Providers**.

| Provider | What it shows | Unlock |
| --- | --- | --- |
| MovieBox | Movies, series, and the OTT hub | Free |
| AniFam | Anime, Watch Together rooms | Needs the 12-hour pass |
| Castle | Movies and series, Live TV sources | Needs the 12-hour pass |
| Music | Songs and playlists | Needs the 12-hour pass |

Notes:

- MovieBox uses `api6.aoneroom.com` through the in-app router and a local
  helper server on port `3000` for stream proxying.
- The MX Player provider code is still in the project, but the app hides it
  and maps it back to MovieBox.
- PikaShow is not a top-level provider. It is a catalogue inside the MovieBox
  OTT hub.
- Live TV channels come from several public sources.

## Account (Supabase Auth)

StreamCore uses Supabase Auth with email and password.

- On first launch, the app shows a **Sign In / Sign Up** screen. Tap **Skip /
  Continue as Guest** to use the app without an account.
- You can also sign in or sign up later from the **Me** tab.
- Sign-up asks for a display name, email, and password. The password field has
  a show or hide button.
- You can sign in with **Sign In** or create a new account with **Sign Up**
  and **Create Account**.
- The session is saved on the device. After sign-in, the **Me** tab shows your
  display name and email address.
- Errors appear in plain text, for example when the email is already in use or
  the password is wrong.
- The Supabase SDK is `supabase-kt`
  (`com.streamcore.app.data.auth.SupabaseAuthManager`).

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
- The sponsor link is a Monetag Direct Link. If the browser blocks pop-ups,
  open the page in a normal browser tab.
- The pass end time is saved on the device. **Settings → About & Community**
  shows the remaining time.

## Settings

The full settings screen has four groups.

- **Media Library**: Watch History and My Watchlist.
- **Preferences**:
  - **Manage Providers**: pick a provider and unlock it when needed.
  - **Watch Together (W2G)** (AniFam only): browse public rooms, join with a
    room code, or create a room.
  - **Manage Categories**: control the Home feed tabs.
  - **Download Preferences**: parallel downloads, concurrent connections, and
    download location.
  - **Player Preferences**: Skip Intro button (on or off) and Next Episode
    Button Timing.
- **Network**:
  - **DNS over HTTPS**: choose Off, Cloudflare (default), Google, AdGuard,
    Quad9, or a custom `https://` URL. A speed test is included.
- **About & Community**:
  - **Check for Updates**: compares the app version with the latest GitHub
    release and shows a message.
  - **12h Pass (Free)**: shows the pass state and remaining time.
  - **Watch Together**: public live rooms and room code join.

## Player

- Uses Media3 ExoPlayer with HLS, DASH, and direct MP4 support.
- The stream sheet shows **Cast to TV**, audio and dub language, subtitles,
  playback speed, video quality, and the episodes list.
- Subtitles load from the stream or from OpenSubtitles.
- Controls: speed, resize mode (`Fit`, `Fill`, `Zoom`), lock mode, night mode,
  brightness and volume swipes, and double-tap seek.
- The **Skip Intro** button and the next-episode button follow the player
  preferences.
- Google Cast uses a foreground cast service and a local helper proxy. The
  phone and the TV must be on the same Wi-Fi. The TV gets the title, poster,
  season and episode data, and starts from the saved position. Some streams
  are sent to the TV without the proxy; H.265 streams are skipped for casting.
- Picture-in-picture starts when you leave the app during playback.
- Watch progress is saved. A title resumes from the saved position until it is
  95% watched.
- For AniFam titles, the player can create, join, or rejoin a Watch Together
  room.

## Music

- Choose **Music** as the provider to open the Music view.
- The Music view has three tabs: **Home**, **Search**, and **Your Library**.
- Music sources: **Music** (YouTube Music), **JioSaavn**, **Gaana**, and
  **Karaoke Mugen**. Switch the source from the provider sheet inside Music.
- **Your Library** has **Liked Songs** and your own playlists. You can create,
  rename, and delete playlists.
- Playback runs in a media session service (`MusicPlaybackService`), so music
  keeps playing in the background and shows on the lock screen and
  notification shade.

## Downloads

- On the **Details** screen, tap **Download Movie** or the episode download
  icon. A download sheet shows the available files and sizes.
- Downloads are saved in the `StreamCore` folder. The app uses the public
  **Movies** folder when it has storage access, then its own external folder,
  then internal storage. An SD card mode is available for external storage.
- Download size and connection count are set in **Download Preferences** and
  the **Download engine** card.
- A direct-download engine handles MP4 files and a segmented HLS engine
  handles HLS streams. Both keep checkpoint data for resume.

## Notifications and Updates

- Notification channels:
  - **StreamCore New Releases** for new and trending titles.
  - **StreamCore App Updates** for new app versions.
- The small icon is the StreamCore icon. The large icon is the poster, or the
  StreamCore logo when no poster is available.
- Tap a new-release notification to open the title's detail screen. The app
  switches to that title's provider first when needed.
- Tap an update notification to open the app and run an update check.
- Turn release alerts on or off in **Me**. A welcome notification is shown
  after the notification permission is granted.
- A WorkManager job checks in the background every 15 to 30 minutes when the
  device has a network. The app also checks when the screen turns on and sets
  an alarm about every 2 hours. New-release alerts have a 2-hour cooldown. It
  does not use Firebase Cloud Messaging or OneSignal.
- Update checks read the latest release from
  `https://api.github.com/repos/ialex4u/Streamcore/releases/latest`.
- **Check for Updates** in settings shows a message when a newer version
  exists. To install the new version, download the APK from the
  [Releases page](https://github.com/ialex4u/Streamcore/releases).

## App Icon

The launcher icon is a custom adaptive icon: an obsidian background with a
gold `SC` monogram and a play accent. A monochrome layer is included for
themed icons on Android 13 and newer.

## Configuration

All keys and links are in one file:

`app/src/main/java/com/streamcore/app/AppConfig.kt`

It holds:

- `SUPABASE_URL` and `SUPABASE_ANON_KEY` for Supabase Auth.
- `SPONSOR_DIRECT_LINK_URL` for the Monetag Direct Link.
- `SUPPORT_SECONDS` (13) for the sponsor timer.
- `UPDATE_API_URL` and `RELEASES_URL` for update checks.

Change these values there to rotate keys or links.

## Build from Source

You need:

- JDK 17
- Android SDK Platform 36 and Build Tools 35 or 36
- Android Studio (latest stable), or the command line with the included
  Gradle 8.10.2 wrapper

The app uses `minSdk` 26, `targetSdk` 36, compile SDK 36, AGP 8.8.2, and
Kotlin 2.2.10.

### Android Studio

1. Clone the repo: `git clone https://github.com/ialex4u/Streamcore.git`
2. Open the `Streamcore` folder in Android Studio.
3. Let Gradle sync finish.
4. Connect an Android device or start an emulator, then press **Run**.

### Command line

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug
./gradlew assembleRelease
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
The minified release APK is written to
`app/build/outputs/apk/release/app-release.apk`.

### GitHub Actions

The workflow at `.github/workflows/build-apk.yml` runs on each push to `main`
and can also be started by hand.

1. Open the **Actions** tab on GitHub.
2. Select **Build Debug and Release APKs** and click **Run workflow**.
3. Wait for the workflow to finish. It runs
   `./gradlew assembleDebug assembleRelease --stacktrace --no-daemon`.
4. Download the `streamcore-debug-apk` artifact (`app-debug.apk`) or the
   `streamcore-release-apk` artifact (`app-release.apk`, minified with R8).
   Artifacts are kept for 14 days.
5. If the optional `RELEASE_KEYSTORE_BASE64` secret is missing, the release
   APK uses the debug signing key.

The release keystore secrets are `RELEASE_KEYSTORE_BASE64`,
`RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`.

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
gradle/                       Version catalog and Gradle wrapper
sample-repo/                  Example files from an earlier version
.github/workflows/            GitHub Actions APK build
```

## Sample Files

The `sample-repo/` folder holds example `repo.json`, `plugins.json`, and
add-on scripts from an earlier version. The current app has no add-on or
plugin loader, so it does not load these files.

## Notes

- On start, the app runs a check for Frida and hooking tools
  (`util/SecurityGuard.kt`). If a hook is found, the app closes.
- The manifest sets `usesCleartextTraffic="true"`. The shared OkHttp clients
  use the DNS-over-HTTPS setting. Cloudflare (`1.1.1.1`) is the default. DoH
  can be changed or turned off in **Settings → Network**.
- The release build uses R8 shrinking, resource shrinking, and debug log
  stripping. It is signed with the debug key unless a release keystore is
  supplied through the `RELEASE_KEYSTORE` environment variables.
- The Supabase URL and publishable key in `AppConfig.kt` are compiled into the
  APK. They are public values, not secrets. Protect your Supabase project with
  Row Level Security rules.
- Do not commit personal access tokens or signing keys to this repository.
- Legal: StreamCore does not host media. Use it within the laws of your
  country.

## Attribution & License

**Credit to `ialex4u` is mandatory.**

Whenever you use, fork, modify, distribute, or reference this code or the app,
you must clearly credit and mention:

> **ialex4u (Syed Kazeem Uddin / StreamCore by ialex4u)**

Put the credit in your app, README, website, release notes, or other place
where people can see it. Do not remove or hide the credit. You may not claim
that you created the original StreamCore app or code.

You may view, use, build, and build upon this code. See [LICENSE](LICENSE) for
the full terms.
