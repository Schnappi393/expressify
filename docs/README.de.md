<div align="center">

🌐 [English](../README.md) · **Deutsch** · [Español](README.es.md) · [Français](README.fr.md) · [Português](README.pt.md) · [Italiano](README.it.md) · [中文](README.zh.md) · [日本語](README.ja.md)

# Expressify

**Nativer Android Spotify-Client im Material 3 Expressive Design**

[![Platform](https://img.shields.io/badge/Android-12%20–%2017%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/Schnappi393/expressify/releases/latest)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4)](#features)
[![Release](https://img.shields.io/badge/Version-v1.13.0-1DB954?logo=spotify&logoColor=white)](https://github.com/Schnappi393/expressify/releases/tag/v1.13.0)
[![Auth](https://img.shields.io/badge/Login-OAuth%202.0%20PKCE-blue)](#2-eigene-kostenlose-spotify-client-id-einrichten)
[![APK](https://img.shields.io/badge/APK-~17%20MB-orange)](https://github.com/Schnappi393/expressify/releases/latest)

[Download (Neuestes Release)](https://github.com/Schnappi393/expressify/releases/latest) · [Screenshots](#screenshots) · [Features](#features) · [Installation](#installation--einrichtung) · [Releases](https://github.com/Schnappi393/expressify/releases)

</div>

> **Mehrsprachigkeit:** Expressify unterstützt nativ **Systemstandard, English, Deutsch, Español, Français, Português und Italiano** – live umschaltbar in den **Einstellungen** oder auf dem **Login-Screen**, ganz ohne Neustart (die Screenshots unten sind auf Englisch).

---

## Was ist Expressify?

**Expressify** ist ein moderner, nativer Android-Client für dein Spotify-Konto – entwickelt mit **Jetpack Compose** und **Material 3 Expressive**. Die App verbindet flüssige 120Hz-Bedienung und dynamische Album-Farbpaletten mit praktischen Extra-Funktionen wie synchronisierten Live-Lyrics inkl. Offline-Übersetzung, 4 konfigurierbaren Home-Screen-Widgets, einem eigenen Equalizer, OLED Desk Mode, Smart Mixes und vollständiger Playlist-Verwaltung.

- **Dual-Engine-Wiedergabe:** Lokale 0ms-Steuerung über das offizielle *Spotify App Remote SDK* mit nahtlosem *Spotify Web API*-Fallback (inkl. Spotify Connect für PC, Lautsprecher & Smartwatch).
- **Kein 5-Nutzer-Limit:** Dank **eigener kostenloser Spotify Client-ID** (OAuth 2.0 PKCE ohne Client Secret) kann jeder die App dauerhaft ohne Entwickler-Slots nutzen.
- **Kompakt & schnell:** Schlanke `arm64-v8a`-Release-APK (~17 MB) mit R8-Optimierung und integriertem In-App-Auto-Updater.

---

## Screenshots

<table>
  <tr>
    <td align="center"><img src="../screenshots/home.png" width="250" alt="Home-Screen"/><br/><sub><b>Startseite &amp; Weiterhören</b></sub></td>
    <td align="center"><img src="../screenshots/player.png" width="250" alt="Vollbild-Player"/><br/><sub><b>Vollbild-Player mit Cover-Farben</b></sub></td>
    <td align="center"><img src="../screenshots/lyrics.png" width="250" alt="Synchronisierte Live-Lyrics"/><br/><sub><b>Synced Lyrics &amp; Übersetzung</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../screenshots/library.png" width="250" alt="Bibliothek &amp; Playlists"/><br/><sub><b>Bibliothek, Ordner &amp; Sortierung</b></sub></td>
    <td align="center"><img src="../screenshots/design_studio.png" width="250" alt="Design-Studio"/><br/><sub><b>Design-Studio &amp; App-Icons</b></sub></td>
    <td align="center"><img src="../screenshots/login_setup.png" width="250" alt="Login &amp; Client-ID Einrichtung"/><br/><sub><b>Login &amp; Schritt-für-Schritt-Guide</b></sub></td>
  </tr>
</table>

---

## Features

### Design & 120Hz-Bedienung
- **Dynamisches Album-Theming:** Farben der gesamten App morphen beim Songwechsel fließend zur Palette des aktuellen Covers (Dark-, Pure-OLED-Black-, Light- & System-Modus).
- **Design-Studio:** Live-Vorschau, Material You, Spotify Classic Grün, einstellbare Cover-Formen sowie **5 adaptive Launcher-Icons**.
- **Butterweiche Gesten:** 120Hz Cover-Swipe zum Skippen, globales Swipe-to-Queue, fingergeführtes Predictive Back (Android 17) und smoothe Scrollbar mit Bounce-Effekt.
- **OLED Desk Mode:** Tiefschwarze `#000000`-Querformat-Tischuhr mit Audio-Visualisierung, 60s-Einbrennschutz und Auto-Hide-Steuerung.
- **Tablet- & Foldable-Support:** Adaptive Layouts mit Navigation Rail und Split-View.

### Wiedergabe, Lyrics & Audio
- **0ms Optimistic UI & schneller Trackwechsel:** Sofortige Reaktion beim Starten/Skippen sowie prädiktives End-of-Track-Polling, damit Cover, Titel und Lyrics exakt mit dem Audio wechseln.
- **Live-Lyrics & Offline-Übersetzung:** Zeitsynchrone Songtexte (inkl. Wort-für-Wort-Highlighting) plus kostenlose On-Device-Übersetzung per Google ML Kit (DE / EN / ES / FR / IT / PT / TR).
- **5-Band Equalizer & Auto-Profile:** Feine Referenz-Presets (u. a. Harman/IEM, Open-Back Warmth, Vocal/Podcast), Bass-Boost und automatischer Profilwechsel je Audio-Ausgang.
- **Sleep-Timer mit Einschlaf-Fade-Out:** Blendet in den letzten 15, 30 oder 60 Sekunden sanft aus und stellt die Lautstärke automatisch wieder her.
- **Spotify Connect Hub:** Schneller Wechsel zwischen Smartphone, PC, Lautsprechern und Smartwatch inklusive Hardware-Lautstärketasten.
- **Sensor-Gesten (optional):** Flip-to-Pause und Shake-to-Skip in 3 Empfindlichkeitsstufen.

### Bibliothek, Playlists, Podcasts & Statistiken
- **Playlist-Profi-Tools:** Eigene Playlists erstellen, Name/Beschreibung/Cover (Android Photo Picker) bearbeiten, Songs per Drag & Drop sortieren, Mehrfachauswahl, Duplikate entfernen sowie Playlists duplizieren & zusammenführen.
- **Sortieren & Organisieren:** Nach „Meist gehört“, „Zuletzt gehört“, Name, Song-Anzahl oder Ersteller sortieren; Raster-/Listenansicht, Anheften, lokale Ordner, Schnellsuche und vollständige Paginierung (auch bei 1.000+ Songs).
- **Smart Mixes & Statistiken:** Lokale Mixe (Vergessene Lieblinge, Jahrzehnte, Künstler), Top-50-Statistiken, Audio-DNA und Wochenrückblick mit 7-Tage-Chart & Uhrzeiten-Heatmap.
- **Wiederherstellen, Importieren & Gestalten:** Sortierung in Spotify speichern, nicht mehr abspielbare Songs finden, frühere Playlist-Stände zurückholen, Playlists aus Text/CSV importieren und exportieren, ganze Ordner abspielen, die Warteschlange als Playlist speichern und eigene Cover gestalten.
- **Schleifen, Sperrliste & Startbildschirm:** Stellen im Song wiederholen oder eigenen Anfang und Schluss festlegen, Songs und Künstler sperren, Tempo und Intro je Podcast merken, Suchergebnisse nach Jahr und Genre filtern und Playlists per Symbol oder Widget vom Startbildschirm starten.
- **Podcasts:** Kapitelmarken, Wiedergabegeschwindigkeit, Episoden-Fortschritt, Benachrichtigungen für neue Folgen und sekundengenauer Button **„Video in Spotify öffnen“**.
- **Teilen als Bild-Karte & Song-Credits:** Lyrics-Zitate als gestylte Karte teilen; Produzenten, Songwriter, Label, ISRC und Wikipedia-Infos direkt im Player.

### System-Integration
- **5 Material 3 Expressive Home-Screen-Widgets:** Compact Pill (3×1), Turntable/Vinyl (2×2), Player Card (4×2) und Expanded Queue (4×3) mit Live-Konfigurator sowie Lieblings-Playlists (4×2).
- **Quick-Settings-Kachel & Musik-Wecker:** Schneller Zugriff aus der Statusleiste und Aufwachen mit deiner Wunsch-Musik.
- **In-App-Updater & Diagnose-Konsole:** Automatische Update-Prüfung über GitHub Releases sowie integrierte „Was ist neu“-Übersicht.

---

## Installation & Einrichtung

### Voraussetzungen
- **Android 12 oder neuer** (`minSdk 31`, `arm64-v8a` – unterstützt Android 12 bis 17)
- Ein **Spotify-Konto** (*Spotify Premium* wird für volle Wiedergabesteuerung empfohlen)
- *Optional, aber empfohlen:* Die offizielle **Spotify-App** für lokale App-Remote-Steuerung und direkte Wiedergabe auf dem Smartphone

---

### 1. APK herunterladen & installieren
1. Öffne die **[Releases-Seite](https://github.com/Schnappi393/expressify/releases/latest)** und lade die aktuelle `Expressify-v*.apk` herunter (ca. 17 MB).
2. Tippe auf die heruntergeladene APK-Datei.
3. Falls Android nachfragt, erlaube deinem Browser bzw. Dateimanager **„Aus dieser Quelle installieren“** und tippe auf **Installieren**.
4. Öffne **Expressify** (zukünftige Updates lassen sich direkt über den integrierten Updater in den Einstellungen laden).

---

### 2. Eigene kostenlose Spotify Client-ID einrichten

> **Warum ist das nötig?** Spotify begrenzt private Entwickler-Apps auf maximal 5 Nutzer. Mit deiner eigenen kostenlosen Client-ID funktioniert Expressify dauerhaft ohne Limit – du brauchst **kein** Extra-Abo, **keine** Vorkenntnisse und **kein** „Client Secret“.

Die Einrichtung dauert einmalig etwa **2 Minuten** (alle Werte lassen sich in der App direkt per 1-Tipp kopieren):

1. **Spotify-Entwicklerseite öffnen & einloggen**  
   Tippe in der App auf **„Spotify Dashboard im Browser öffnen“** (oder gehe zu [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard)) und melde dich normal mit deinem Spotify-Konto an.
2. **Neue App erstellen (`Create app`)**  
   Klicke auf **Create app** und fülle diese Felder beliebig aus:
   - **App name:** z. B. `Expressify`
   - **App description:** z. B. `Musikplayer`
   - **Website:** einfach leer lassen
3. **Werte eintragen (unbedingt exakt übernehmen)**

   | Feld im Spotify Dashboard | Exakter Wert |
   | :--- | :--- |
   | **Redirect URI** | `spotifyexpressive://callback` |
   | **Android Package Name** | `com.spotify.expressive` |
   | **SHA-1 Fingerprint** | `71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12` |

   > **Wichtig:** Bei **Redirect URIs** musst du nach dem Einfügen rechts neben dem Feld unbedingt auf **Add** tippen, sodass `spotifyexpressive://callback` in der Liste darunter erscheint – **kein `/` am Ende** und **keine Leerzeichen**.
4. **APIs aktivieren**  
   Setze bei **„Which API/SDKs are you planning to use?“** die Haken bei **Web API** und **Android** (bzw. *Android SDK*).
5. **Bedingungen akzeptieren & speichern**  
   Scrolle ganz nach unten, hake **Developer Terms of Service** an und klicke auf **Save**.
6. **Client ID kopieren & in der App verbinden**  
   Öffne deine neue App unter **Settings → Basic Information**, kopiere die 32-stellige **Client ID** (**nicht** das *Client Secret*!), füge sie oben auf dem Login-Screen der App ein und tippe auf **„Mit Spotify verbinden“**.

---

### Fehlerhilfe (FAQ)
- **`redirect_uri: not matching configuration`**  
  Prüfe im Spotify Dashboard unter *Settings → Edit*, ob `spotifyexpressive://callback` komplett kleingeschrieben, ohne `/` am Ende, per **Add** hinzugefügt **und** ganz unten mit **Save** gespeichert wurde.
- **„Muss genau 32 Hex-Zeichen lang sein“**  
  Überprüfe, ob versehentlich Leerzeichen mitkopiert oder das *Client Secret* statt der *Client ID* eingefügt wurde.
- **Spotify App Remote verbindet sich nicht direkt**  
  Öffne die offizielle Spotify-App kurz einmal, stelle sicher, dass du dort eingeloggt bist, und tippe in Expressify unter **Einstellungen** auf die manuelle **App-Remote-Freigabe**.

---

## Hinweis & Haftungsausschluss

Expressify ist ein unabhängiges, inoffizielles Drittanbieter-Projekt und steht in keiner Verbindung zu Spotify AB. „Spotify“ ist ein eingetragenes Markenzeichen von Spotify AB. Die App nutzt ausschließlich die offiziellen Spotify-Schnittstellen (Web API & Android App Remote SDK) mit sicherem OAuth 2.0 PKCE-Login.
