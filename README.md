<div align="center">

🌐 **English** · [Deutsch](docs/README.de.md) · [Español](docs/README.es.md) · [Français](docs/README.fr.md) · [Português](docs/README.pt.md) · [Italiano](docs/README.it.md) · [中文](docs/README.zh.md) · [日本語](docs/README.ja.md)

# Expressify

**Native Android Spotify client in Material 3 Expressive design**

[![Platform](https://img.shields.io/badge/Android-12%20–%2017%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/Schnappi393/expressify/releases/latest)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4)](#features)
[![Release](https://img.shields.io/badge/Version-v1.13.0-1DB954?logo=spotify&logoColor=white)](https://github.com/Schnappi393/expressify/releases/tag/v1.13.0)
[![Auth](https://img.shields.io/badge/Login-OAuth%202.0%20PKCE-blue)](#2-set-up-your-own-free-spotify-client-id)
[![APK](https://img.shields.io/badge/APK-~17%20MB-orange)](https://github.com/Schnappi393/expressify/releases/latest)

[Download (Latest Release)](https://github.com/Schnappi393/expressify/releases/latest) · [Screenshots](#screenshots) · [Features](#features) · [Installation](#installation--setup) · [Releases](https://github.com/Schnappi393/expressify/releases)

</div>

> **Multi-language support:** Expressify natively supports **System default, English, Deutsch, Español, Français, Português, and Italiano** — switchable live right from **Settings** or the **Login screen** with no restart required (screenshots below are shown in English).

---

## What is Expressify?

**Expressify** is a modern, native Android client for your Spotify account built with **Jetpack Compose** and **Material 3 Expressive**. It combines fluid 120Hz motion and dynamic album-cover color palettes with powerful extras like synced live lyrics with offline translation, 4 configurable home screen widgets, a custom equalizer, OLED Desk Mode, local Smart Mixes, and full playlist management.

- **Dual-Engine Playback:** Zero-latency local control via the official *Spotify App Remote SDK* with seamless *Spotify Web API* fallback (including Spotify Connect for PC, speakers, and smartwatches).
- **No 5-User Limit:** Bring your own free Spotify Client ID (OAuth 2.0 PKCE, no Client Secret required) so anyone can use the app permanently without hitting developer allowlist limits.
- **Compact & Fast:** Slim `arm64-v8a` release APK (~17 MB) with R8 optimization and a built-in in-app auto-updater.

---

## Screenshots

<table>
  <tr>
    <td align="center"><img src="screenshots/home.png" width="250" alt="Home Screen"/><br/><sub><b>Home &amp; Continue Listening</b></sub></td>
    <td align="center"><img src="screenshots/player.png" width="250" alt="Now Playing Player"/><br/><sub><b>Full-Screen Player &amp; Visualizer</b></sub></td>
    <td align="center"><img src="screenshots/lyrics.png" width="250" alt="Synced Live Lyrics"/><br/><sub><b>Synced Lyrics &amp; Translation</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="screenshots/library.png" width="250" alt="Library &amp; Playlists"/><br/><sub><b>Library, Folders &amp; Sorting</b></sub></td>
    <td align="center"><img src="screenshots/design_studio.png" width="250" alt="Design Studio"/><br/><sub><b>Design Studio &amp; App Icons</b></sub></td>
    <td align="center"><img src="screenshots/login_setup.png" width="250" alt="Login &amp; Client ID Setup"/><br/><sub><b>Login &amp; Step-by-Step Guide</b></sub></td>
  </tr>
</table>

---

## Features

### Design & 120Hz Experience
- **Dynamic Album Theming:** Colors across the entire app morph smoothly to match the current album cover palette (Dark, Pure OLED Black, Light & System modes).
- **Design Studio:** Live preview, Material You, Spotify Classic Green, customizable cover shapes, and **5 adaptive launcher icons**.
- **Fluid Gestures:** 120Hz cover swipe to skip, global swipe-to-queue, finger-driven Predictive Back (Android 17), and smooth bounce scrollbar.
- **OLED Desk Mode:** Pitch-black `#000000` landscape desk clock with audio visualization, 60s burn-in protection, and auto-hide controls.
- **Tablet & Foldable Support:** Adaptive layouts with navigation rail and split views.

### Playback, Lyrics & Audio
- **0ms Optimistic UI & Instant Track Transitions:** Immediate visual response on play/skip plus predictive end-of-track polling so cover art, title, and lyrics switch right alongside the audio.
- **Live Lyrics & Offline Translation:** Time-synced lyrics (with word-by-word highlighting) plus free on-device translation via Google ML Kit (DE / EN / ES / FR / IT / PT / TR).
- **5-Band Equalizer & Auto Profiles:** Refined reference presets (including Harman/IEM, Open-Back Warmth, Vocal/Podcast), bass boost, and automatic profile switching per audio output.
- **Sleep Timer with Smooth Fade-Out:** Gently fades out over the final 15, 30, or 60 seconds and automatically restores volume afterward.
- **Spotify Connect Hub:** Fast switching between phone, PC, speakers, and smartwatch with hardware volume key support.
- **Optional Sensor Gestures:** Flip-to-pause and shake-to-skip with 3 sensitivity levels.

### Library, Playlists, Podcasts & Stats
- **Playlist Power Tools:** Create playlists, edit name/description/cover (Android Photo Picker), drag & drop reordering, multi-select, duplicate removal, and duplicate/merge playlists.
- **Sorting & Organization:** Sort by Most Played, Recently Played, name, track count, or owner; grid/list view, pinned playlists, local folders, quick search, and full pagination (1,000+ songs).
- **Smart Mixes & Stats:** Local mixes (Forgotten Favorites, Decades, Artists), Top 50 stats, Audio DNA, and weekly recap with a 7-day chart & listening-hours heatmap.
- **Restore, Import & Design:** Save a sorted order in Spotify, find songs that no longer play, bring back earlier playlist versions, import playlists from text/CSV and export them, play whole folders, save the queue as a playlist, and design your own covers.
- **Loops, Blocklist & Home Screen:** Loop a section of a song or give it its own start and end, block songs and artists, remember speed and intro per podcast, filter search results by year and genre, and start playlists from a home screen icon or widget.
- **Podcasts:** Chapters, playback speed, episode progress, new-episode notifications, and a timestamped **"Open video in Spotify"** button.
- **Shareable Image Cards & Song Credits:** Share lyrics quotes as styled cards; view producers, songwriters, label, ISRC, and Wikipedia info right inside the player.

### System Integration
- **5 Material 3 Expressive Home Screen Widgets:** Compact Pill (3×1), Turntable/Vinyl (2×2), Player Card (4×2), and Expanded Queue (4×3) with a live configurator, plus Favorite Playlists (4×2).
- **Quick Settings Tile & Music Alarm:** Instant control from the notification shade and wake up to your favorite music.
- **In-App Updater & Diagnostics Console:** Automatic update checks via GitHub Releases plus an in-app "What's New" sheet.

---

## Installation & Setup

### Requirements
- **Android 12 or newer** (`minSdk 31`, `arm64-v8a` — supports Android 12 through 17)
- A **Spotify account** (*Spotify Premium* is recommended for full playback control)
- *Optional, recommended:* The official **Spotify app** for local App Remote control and direct on-device playback

---

### 1. Download & Install the APK
1. Open the **[Releases page](https://github.com/Schnappi393/expressify/releases/latest)** and download the latest `Expressify-v*.apk` (~17 MB).
2. Tap the downloaded APK file.
3. If prompted by Android, enable **"Install from unknown sources"** for your browser or file manager, then tap **Install**.
4. Open **Expressify** (future updates can be installed directly via the built-in updater in Settings).

---

### 2. Set Up Your Own Free Spotify Client ID

> **Why is this required?** Spotify limits personal developer apps to a maximum of 5 users. Using your own free Client ID lets you use Expressify permanently with no limit — you do **not** need a paid developer plan, coding knowledge, or a **Client Secret**.

Setup takes about **2 minutes** once (all values can be copied with 1 tap directly inside the app):

1. **Open the Spotify Developer Dashboard & sign in**  
   Tap **"Open Spotify Dashboard in browser"** in the app (or visit [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard)) and log in with your regular Spotify account.
2. **Create a new app (`Create app`)**  
   Click **Create app** and fill in the basic fields with any values you like:
   - **App name:** e.g. `Expressify`
   - **App description:** e.g. `Music player`
   - **Website:** leave empty
3. **Enter these exact values**

   | Field in Spotify Dashboard | Exact Value |
   | :--- | :--- |
   | **Redirect URI** | `spotifyexpressive://callback` |
   | **Android Package Name** | `com.spotify.expressive` |
   | **SHA-1 Fingerprint** | `71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12` |

   > **Important:** Under **Redirect URIs**, make sure to click **Add** next to the input field so that `spotifyexpressive://callback` appears in the list below — **no trailing `/`** and **no spaces**.
4. **Enable APIs**  
   Under **"Which API/SDKs are you planning to use?"**, check **Web API** and **Android** (or *Android SDK*).
5. **Accept terms & save**  
   Scroll to the bottom, check **Developer Terms of Service**, and click **Save**.
6. **Copy your Client ID & connect**  
   Open your new app under **Settings → Basic Information**, copy the 32-character **Client ID** (**not** the *Client Secret*!), paste it into the input field on the app's login screen, and tap **"Connect with Spotify"**.

---

### Troubleshooting (FAQ)
- **`redirect_uri: not matching configuration`**  
  In the Spotify Dashboard under *Settings → Edit*, make sure `spotifyexpressive://callback` is all lowercase, has no trailing `/`, was added with **Add**, **and** was saved at the bottom with **Save**.
- **"Must be 32 hex characters long"**  
  Check that no extra spaces were copied and that you pasted your **Client ID**, not your *Client Secret*.
- **Spotify App Remote won't connect right away**  
  Open the official Spotify app once, make sure you are signed in there, and trigger manual **App Remote authorization** from Expressify's Settings.

---

## Build from Source

The Kotlin source code is in [`app/`](app). See [Building Expressify](docs/BUILDING.md) for the steps.

---

## Disclaimer

Expressify is an independent, unofficial third-party project and is not affiliated with Spotify AB. "Spotify" is a registered trademark of Spotify AB. The app exclusively uses official Spotify interfaces (Web API & Android App Remote SDK) with secure OAuth 2.0 PKCE authentication.
