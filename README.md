<div align="center">
  <img src="app/src/main/res/drawable/ytm_rs_logo.png" width="96" height="96" alt="MusicNow Logo" />
  <h1>MusicNow</h1>
  <p><strong>A fast, customizable YouTube Music player for Android</strong></p>
  <p>
    <a href="https://github.com/muuo404/Music-Now/releases">
      <img src="https://img.shields.io/github/v/release/muuo404/Music-Now?label=Download&color=FF3048" alt="Latest Release" />
    </a>
    <img src="https://img.shields.io/badge/Platform-Android%207.0%2B-3DDC84" alt="Android 7.0+" />
    <img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="License GPL-3.0" />
  </p>
</div>

---

## About

**MusicNow** is an open-source Android music player inspired by the design of [ytm-rs](https://github.com/grapedjuice/ytm-rs). It brings streaming music, music videos, live word-synced lyrics, offline downloads, and visual themes together in a clean, responsive app.

## Features

- **Custom Themes & Dynamic Artwork**: Choose from six distinct visual styles (`ytm-rs`, `YouTube Music`, `Spotify`, `Apple Music`, `Tidal`, and `Minimalist`), switch between light and dark modes, pick custom accent colors, and enjoy backgrounds that smoothly match your current album cover.
- **Music & Video Switching**: Listen in audio mode or switch to the **Video** tab inside Now Playing to watch the music video seamlessly from the exact same timestamp.
- **Word-by-Word Karaoke Lyrics**: Sing along with smooth, frame-synced word highlights, instrumental break indicators, and tap-to-seek navigation on any lyric line.
- **Offline Downloads**: Download tracks, albums, and playlists directly to your phone for offline listening, and view or manage saved storage inside Library and Settings.
- **Background Playback Controls**: Control play, pause, next, and previous track skips smoothly from your lock screen, notification shade, or Bluetooth headphones and speakers.
- **YouTube Music Account Sync**: Sign in with your Google account to unlock personalized Home mixes, Liked Songs, saved albums, followed artists, playlists, and listening history.
- **Import from Spotify**: Link your Spotify account or paste a Spotify playlist link in Settings to bring your playlists and Liked Songs into your MusicNow library.
- **Explore, Search & Equalizer**: Browse charts, moods, and genres, search quickly across songs, albums, and artists, tune playback with a 10-band equalizer, or set a sleep timer.

## Download & Install

1. Open the [Releases](https://github.com/muuo404/Music-Now/releases) page on your phone and download the latest `.apk` file.
2. Tap the downloaded file to start installation (requires **Android 7.0** or newer).
3. If Android asks for permission to install apps from your browser or file manager, allow it and finish installing.
4. Open **MusicNow** and start listening right away—signing in is optional.

## Release checklist

The Android crash-ingest URL is the public `crash.report.url` in the tracked root `application.properties`. Replace its placeholder with the full HTTPS endpoint ending in `/v1/crash-reports`, then sync and Run in Android Studio or rebuild the APK to pick up changes. A nonblank `CRASH_REPORT_URL` environment variable overrides the file for local/CI builds; clear it to return to the tracked default. Invalid or placeholder URLs disable debug uploads. Signed local builds and tag releases require a valid endpoint with `/readyz` returning HTTP 200. This URL is not the server-only `DATABASE_URL`: never add Neon credentials or tokens to `application.properties`. Verify an actual device-origin upload and the published privacy policy's manual indefinite-retention disclosure before public release.

1. Keep the original release keystore backed up privately. Configure `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` as GitHub Actions secrets; never commit the key or passwords. Confirm its SHA-256 signer fingerprint is `00:CF:F7:C7:76:17:08:93:E5:2A:98:CF:D2:4C:80:94:42:1F:94:51:34:65:4E:BA:EC:20:4E:47:7E:06:44:56`.
2. Increase both `versionName` (stable `MAJOR.MINOR.PATCH`) and `versionCode` in `app/build.gradle.kts`. Run `./gradlew testDebugUnitTest --no-daemon`; test an in-place upgrade from the existing signed APK on a device.
3. Run this workflow in `muuo404/Music-Now` (the current local `origin` points elsewhere). Before the first new tag, establish the verified `v1.0.1` baseline there using the previously distributed APK (package `com.cloudmint.musicnow`, `versionCode` 2, signer above), named `music-now-v1.0.1.apk`. After that, push a matching newer `vMAJOR.MINOR.PATCH` tag. CI fails closed if it cannot verify the previous release or the signer. Manual workflow runs produce only an unsigned CI artifact, not a GitHub Release.
4. Check the published APK and `.apk.sha256` digest, and verify the downloaded APK with `apksigner verify --verbose --print-certs`. A signer mismatch cannot be installed as an in-place upgrade: stop rollout and document an uninstall/reinstall migration instead. GitHub distribution does not imply Play Protect certification.

## Quick Tips

- **Personalize the look**: Visit **Settings** to preview themes, change the cover shape, adjust background brightness, or choose your preferred audio quality.
- **Import playlists from Spotify**: Go to **Settings > Spotify Link & Import** (or tap **Import from Spotify** in your Playlists tab) to connect Spotify and transfer your playlists.
- **Refresh any page**: Pull down on Home, Explore, Library, albums, playlists, or artist pages at any time to refresh content.

## Disclaimer

MusicNow is an independent open-source project built for personal use. It is not affiliated with, endorsed by, or sponsored by YouTube, Google, or Spotify.

## License

Released under the **GNU General Public License v3.0 (GPL-3.0)**.
