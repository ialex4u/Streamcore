# StreamCore

StreamCore is an open-source Android streaming player built with Kotlin and Jetpack Compose.
It runs community JavaScript add-ons, plays HLS, DASH, and direct MP4 links through Media3
ExoPlayer, tracks watch progress, and saves direct MP4 files for offline viewing.

StreamCore does not host or provide any media. Add-ons are separate community projects.
Use only content you have the legal right to stream or download.

## Features

- OLED dark Compose UI with Home, Search, Library, Extensions, and Settings tabs.
- CloudStream-style repositories: `repo.json` with `pluginLists`, and `plugins.json` add-on lists.
- JavaScript add-on runtime with `httpGet`, `httpPost`, and `jsoupSelect` helpers.
- Media3 ExoPlayer player with:
  - Adaptive HLS, DASH, and direct MP4 playback.
  - Custom request headers and referer per stream link.
  - `.srt`, `.vtt`, `.ass`, and `.ssa` subtitles with font size and color settings.
  - Audio and subtitle track selection, playback speed `0.5x` to `2.0x`, and `Fit`/`Fill`/`Zoom` resize.
  - Brightness and volume swipes, double-tap seek, lock mode, and auto-hiding controls.
  - Source switching that keeps the current timestamp.
  - Wait-history saving with resume below 90% watched and next/previous episode controls.
- Offline downloads through Android `DownloadManager` in a foreground service.
  Completed MP4 files appear under **Library -> Downloads** and play offline.
- Room database for installed add-ons, watch history, and bookmarks.
- DataStore settings for default quality, seek step, and subtitle style.

## Requirements

- JDK 17
- Android SDK Platform 34 and Build Tools 34.0.0
- Gradle 8.10.2 (the wrapper is included)

The app has `minSdk` 26 and `targetSdk` 34.

## Build the APK with GitHub Actions

1. Push this project to a GitHub repository on the `main` branch.
2. Open the repository on GitHub and go to the **Actions** tab.
3. Select **Build Debug and Release APKs** and click **Run workflow** (or just push a commit to `main`).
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

## Host the Sample Community Repository

The `sample-repo/` folder contains a ready-to-host repository with two add-ons:
**Internet Archive** streams public-domain classic movies, cartoons, and sci-fi
or horror films from `archive.org`. **Stream Hub** merges trending movies, popular
series, Hindi and regional films, anime, and live TV into one native catalog and
resolves streams without opening any website. No API key is needed.

### 1. Replace the placeholders

Every URL uses these placeholders:

- `<YOUR_GITHUB_USER>`: your GitHub user name.
- `<YOUR_REPO_NAME>`: the name of the repository that holds this project.

Replace them in:

- `sample-repo/repo.json`
- `sample-repo/plugins.json`

For example, if your user name is `example` and your repository is `streamcore`:

```json
{
  "name": "StreamCore Community Hub",
  "description": "Open-source public-domain media add-ons for StreamCore",
  "manifestVersion": 1,
  "pluginLists": [
    "https://raw.githubusercontent.com/example/streamcore/main/sample-repo/plugins.json"
  ]
}
```

### 2. Push the files to GitHub

Commit `sample-repo/` to the `main` branch. GitHub raw URLs work immediately
after the push, so no extra hosting step is needed.

You can also enable GitHub Pages for the repository and host the same files at
`https://<YOUR_GITHUB_USER>.github.io/<YOUR_REPO_NAME>/sample-repo/repo.json`.
Update the `pluginLists` URL in `repo.json` to the Pages URL if you prefer.

### 3. Add the repository in StreamCore

1. Open StreamCore and go to the **Extensions** tab.
2. Paste your `repo.json` raw URL into **Add Repository**, for example:
   `https://raw.githubusercontent.com/<YOUR_GITHUB_USER>/<YOUR_REPO_NAME>/main/sample-repo/repo.json`
3. Tap **Add Repository**. StreamCore reads `repo.json`, loads `plugins.json`,
   and shows the **Internet Archive** add-on under **Community Add-Ons**.
4. Tap **Install**. StreamCore downloads and caches the add-on script.
5. Go to **Home**. The add-on home page shows classic films and cartoons.
   Tap a title, then tap an episode to play it.

## Add Other Community Add-Ons

StreamCore accepts standard CloudStream-style manifests.

### `repo.json`

```json
{
  "name": "My Repository",
  "description": "What this repository contains",
  "manifestVersion": 1,
  "pluginLists": [
    "https://example.com/plugins.json"
  ]
}
```

`pluginLists` entries can be absolute URLs or paths relative to `repo.json`.

### `plugins.json`

`plugins.json` can be a JSON array of add-ons, or an object with a `plugins`
or `addons` array. Optional fields can be left out. Supported fields:

- `id` or `internalName`: add-on identity. If both are missing, `scriptUrl` is used.
- `name`: display name.
- `version`: integer version.
- `description`: short text shown in Extensions.
- `authors`: array of strings, a single string, or a comma-separated string.
- `tvTypes`: array of `Movie`, `TvSeries`, `Anime`, `Live`, `Documentary`.
  Unknown types are ignored.
- `iconUrl`, `language`, `baseUrl`: optional metadata.
- `scriptUrl` or `url`: URL of the add-on JavaScript file.

### Add-On JavaScript Contract

An add-on script defines an `addon` object or global functions:

```javascript
const addon = {
  getMainPage(addon) {},          // -> [{ title, items: [MediaItem] }]
  search(addon, query) {},        // -> [MediaItem]
  load(addon, url) {},            // -> MediaDetails
  loadLinks(addon, episodeData) {}, // -> [StreamLink]
};
```

Available helpers inside the script:

- `httpGet(url, headers)` returns the response body as a string.
- `httpPost(url, body, headers)` returns the response body as a string.
- `jsoupSelect(html, cssQuery)` returns matched elements as a JSON string.

Data shapes match `app/src/main/java/com/streamcore/app/engine/AddonModels.kt`.
Each add-on call runs in an isolated WebView with a 30 second timeout.

### Shortcodes, Nested Repositories, and Stremio Add-Ons

**Add Repository** accepts a full URL or one of the built-in shortcodes:
`phisherrepo`, `csx`, `cncverse`, `megarepo`, `yuzono`, and `salmanbappi`.
Nested `pluginLists` are followed automatically, and CloudStream `.cs3` entries
and Aniyomi extensions are labeled instead of failing silently.

Any `manifest.json` URL (or `stremio://` link) is detected as a Stremio add-on
and runs natively through its catalog, meta, and stream endpoints. The
**Stremio Add-Ons** card has one-tap presets for Anime Kitsu, Cyberflix Catalog,
MediaFusion, and Torrentio, plus a field for any custom manifest URL.

## Downloads and Offline Playback

- On the **Details** screen, tap **Download MP4** to save the first direct MP4
  stream for the title.
- In the **Player**, tap **Download** in the bottom control row. This button
  appears only for direct MP4, M4V, or WebM links. HLS and DASH streams cannot
  be saved with the system download manager.
- Downloaded files live in the app's external Downloads folder and show under
  **Library -> Downloads** with live progress.
- Tap a completed download, or its play button, to play it offline.
- Tap the trash icon to cancel or remove a download.

## Project Structure

```
app/src/main/java/com/streamcore/app/
  StreamCoreApp.kt            Application setup and shared services
  MainActivity.kt             Single activity for Compose navigation
  engine/                     Add-on models, runtime, repository manager
  data/                       Room database, DataStore settings, downloads
  ui/navigation/              Routes and bottom navigation
  ui/player/                  ExoPlayer screen and player ViewModel
  ui/screens/                 Home, Search, Library, Extensions, Settings, Details
  ui/components/              Shared Compose components
  ui/theme/                   OLED dark theme
sample-repo/                  Ready-to-host sample repository
.github/workflows/            GitHub Actions APK build
```

## Notes

- The release build uses R8 shrinking, resource shrinking, class repackaging,
  and debug log stripping. It is signed with the debug key unless a release
  keystore is supplied through the `RELEASE_KEYSTORE` environment variables.
- Cleartext HTTP is disabled outside `localhost` and `127.0.0.1` by
  `res/xml/network_security_config.xml`. Only system CAs are trusted, so
  user-installed proxy certificates are rejected.
- The shared `OkHttpClient` uses Cloudflare DNS-over-HTTPS (`1.1.1.1` and
  `1.0.0.1` bootstrap) with a system-DNS fallback.
- Built-in repository URLs, shortcodes, presets, and directory endpoints are
  XOR-encoded in `SecurityVault.kt` and decoded only in memory.
- Home and Search merge all enabled sources into unified categories, and the
  player shows generic `Server 1`, `Server 2`, ... labels with automatic
  fallback to the next server when one fails.
- The sample Internet Archive add-on only uses public-domain collections on
  `archive.org`.
