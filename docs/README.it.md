<div align="center">

🌐 [English](../README.md) · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · [Português](README.pt.md) · **Italiano** · [中文](README.zh.md) · [日本語](README.ja.md)

# Expressify

**Client Spotify nativo per Android in stile Material 3 Expressive**

[![Platform](https://img.shields.io/badge/Android-12%20–%2017%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/Schnappi393/expressify/releases/latest)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4)](#funzionalità)
[![Release](https://img.shields.io/badge/Version-v1.13.0-1DB954?logo=spotify&logoColor=white)](https://github.com/Schnappi393/expressify/releases/tag/v1.13.0)
[![Auth](https://img.shields.io/badge/Login-OAuth%202.0%20PKCE-blue)](#2-configura-il-tuo-client-id-spotify-gratuito)
[![APK](https://img.shields.io/badge/APK-~17%20MB-orange)](https://github.com/Schnappi393/expressify/releases/latest)

[Scarica (Ultima versione)](https://github.com/Schnappi393/expressify/releases/latest) · [Screenshot](#screenshot) · [Funzionalità](#funzionalità) · [Installazione](#installazione-e-configurazione) · [Rilasci](https://github.com/Schnappi393/expressify/releases)

</div>

> **Supporto multilingua:** Expressify supporta nativamente **Sistema, English, Deutsch, Español, Français, Português e Italiano** — selezionabile dal vivo dalle **Impostazioni** o dalla schermata di **accesso**, senza riavvio (gli screenshot qui sotto sono in inglese).

---

## Cos'è Expressify?

**Expressify** è un client Android nativo moderno per il tuo account Spotify, sviluppato con **Jetpack Compose** e **Material 3 Expressive**. Unisce animazioni fluide a 120Hz e palette dinamiche tratte dalla copertina dell'album a funzioni extra come testi sincronizzati con traduzione offline, 4 widget configurabili, equalizzatore personalizzato, modalità OLED Desk, Smart Mixes e gestione completa delle playlist.

- **Riproduzione Dual-Engine:** Controllo locale senza latenza tramite *Spotify App Remote SDK* ufficiale con fallback automatico alla *Spotify Web API* (incluso Spotify Connect per PC, altoparlanti e smartwatch).
- **Nessun limite di 5 utenti:** Usa il tuo Client ID gratuito di Spotify (OAuth 2.0 PKCE, senza Client Secret) per utilizzare l'app senza restrizioni.
- **Compatta e veloce:** APK `arm64-v8a` ottimizzato con R8 (~17 MB) e updater automatico integrato.

---

## Screenshot

<table>
  <tr>
    <td align="center"><img src="../screenshots/home.png" width="250" alt="Home"/><br/><sub><b>Home e Continua ad ascoltare</b></sub></td>
    <td align="center"><img src="../screenshots/player.png" width="250" alt="Player"/><br/><sub><b>Player a schermo intero</b></sub></td>
    <td align="center"><img src="../screenshots/lyrics.png" width="250" alt="Testi sincronizzati"/><br/><sub><b>Testi live e traduzione</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../screenshots/library.png" width="250" alt="Libreria"/><br/><sub><b>Libreria, cartelle e ordinamento</b></sub></td>
    <td align="center"><img src="../screenshots/design_studio.png" width="250" alt="Design Studio"/><br/><sub><b>Design Studio e icone</b></sub></td>
    <td align="center"><img src="../screenshots/login_setup.png" width="250" alt="Login"/><br/><sub><b>Login e guida passo-passo</b></sub></td>
  </tr>
</table>

---

## Funzionalità

### Design ed esperienza a 120Hz
- **Temi dinamici per album:** I colori dell'intera app cambiano fluidamente in base alla copertina corrente (Dark, Pure OLED Black, Light e Sistema).
- **Design Studio:** Anteprima live, Material You, Spotify Classic Green, forme copertina personalizzabili e **5 icone adattive**.
- **Gesti fluidi:** Swipe sulla copertina a 120Hz per cambiare brano, swipe-to-queue globale, gesto indietro predittivo (Android 17) e scrollbar fluida con bounce.
- **Modalità OLED Desk:** Orologio orizzontale nero puro `#000000` con visualizzatore audio, protezione burn-in ogni 60 s e controlli a scomparsa.
- **Supporto tablet e pieghevoli:** Layout adattivi con navigation rail e split view.

### Riproduzione, testi e audio
- **UI ottimistica a 0ms e cambio brano istantaneo:** Risposta immediata su play/skip e polling predittivo a fine traccia per sincronizzare copertina, titolo e testi con l'audio.
- **Testi live e traduzione offline:** Evidenziazione parola per parola e traduzione locale gratuita tramite Google ML Kit (DE / EN / ES / FR / IT / PT / TR).
- **Equalizzatore a 5 bande e profili auto:** Preset calibrati (Harman/IEM, Open-Back Warmth, Vocal/Podcast), bass boost e cambio automatico per uscita audio.
- **Timer di spegnimento con fade-out:** Abbassa dolcemente il volume negli ultimi 15, 30 o 60 secondi e lo ripristina automaticamente.
- **Spotify Connect Hub:** Passaggio rapido tra smartphone, PC, altoparlanti e smartwatch con controllo dai tasti volume fisici.
- **Gesti con sensori (opzionali):** Capovolgi per mettere in pausa e scuoti per saltare (3 livelli di sensibilità).

### Libreria, playlist, podcast e statistiche
- **Strumenti pro per playlist:** Crea playlist, modifica nome/descrizione/copertina (Android Photo Picker), riordino drag & drop, selezione multipla, rimozione duplicati, duplica e unisci playlist.
- **Organizzazione:** Ordina per più ascoltati, recenti, nome, numero di brani o autore; vista griglia/elenco, playlist fissate, cartelle locali, ricerca rapida e paginazione completa (1.000+ brani).
- **Smart Mixes e statistiche:** Mix locali (Preferiti dimenticati, Decenni, Artisti), Top 50, Audio DNA e riepilogo settimanale con grafico 7 giorni e mappa oraria.
- **Ripristinare, importare e creare:** Salva l’ordine in Spotify, trova i brani non più riproducibili, recupera versioni precedenti, importa playlist da testo/CSV ed esportale, riproduci cartelle intere, salva la coda come playlist e crea le tue copertine.
- **Loop, blocchi e schermata Home:** Ripeti un passaggio o dai a un brano un inizio e una fine personalizzati, blocca brani e artisti, ricorda velocità e intro di ogni podcast, filtra la ricerca per anno e genere e avvia playlist da un’icona o un widget.
- **Podcast:** Capitoli, velocità di riproduzione, avanzamento, notifiche nuovi episodi e pulsante **"Apri video in Spotify"** al secondo esatto.
- **Schede da condividere e crediti:** Condividi citazioni dei testi come immagine; consulta produttori, autori, etichetta, ISRC e info Wikipedia.

### Integrazione di sistema
- **5 widget Material 3 Expressive:** Compact Pill (3×1), Turntable/Vinyl (2×2), Player Card (4×2) e Expanded Queue (4×3) con configuratore live, più Playlist preferite (4×2).
- **Tile Impostazioni rapide e sveglia musicale:** Controllo rapido dalla tendina e sveglia con la tua musica preferita.
- **Updater integrato e console di diagnostica:** Controllo automatico da GitHub Releases e schermata "Novità".

---

## Installazione e configurazione

### Requisiti
- **Android 12 o successivo** (`minSdk 31`, `arm64-v8a` — compatibile con Android 12–17)
- Un **account Spotify** (*Spotify Premium* consigliato per il controllo completo)
- *Opzionale, consigliata:* L'**app ufficiale Spotify** per App Remote e riproduzione locale

---

### 1. Scarica e installa l'APK
1. Apri la **[pagina Releases](https://github.com/Schnappi393/expressify/releases/latest)** e scarica l'ultimo `Expressify-v*.apk` (~17 MB).
2. Tocca il file APK scaricato.
3. Se richiesto da Android, abilita **"Installa app sconosciute"** per il browser o file manager e tocca **Installa**.
4. Apri **Expressify** (i futuri aggiornamenti sono disponibili direttamente nelle Impostazioni).

---

### 2. Configura il tuo Client ID Spotify gratuito

> **Perché è necessario?** Spotify limita le app sviluppatore personali a 5 utenti. Con il tuo Client ID gratuito usi Expressify senza limiti — **senza** piano a pagamento, conoscenze tecniche o *Client Secret*.

La configurazione richiede circa **2 minuti** una sola volta (tutti i valori si copiano con 1 tocco dall'app):

1. **Apri la Spotify Developer Dashboard e accedi**  
   Apri la dashboard dal pulsante nell'app (oppure vai su [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard)) e accedi con il tuo account Spotify.
2. **Crea una nuova app (`Create app`)**  
   Fai clic su **Create app** e compila i campi base:
   - **App name:** es. `Expressify`
   - **App description:** es. `Music player`
   - **Website:** lascia vuoto
3. **Inserisci esattamente questi valori**

   | Campo nella Spotify Dashboard | Valore esatto |
   | :--- | :--- |
   | **Redirect URI** | `spotifyexpressive://callback` |
   | **Android Package Name** | `com.spotify.expressive` |
   | **SHA-1 Fingerprint** | `71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12` |

   > **Importante:** Per **Redirect URIs**, premi assolutamente **Add** accanto al campo affinché `spotifyexpressive://callback` compaia nella lista sotto — **senza `/` finale** e **senza spazi**.
4. **Abilita le API**  
   In **"Which API/SDKs are you planning to use?"**, seleziona **Web API** e **Android** (o *Android SDK*).
5. **Accetta i termini e salva**  
   Scorri fino in fondo, spunta **Developer Terms of Service** e premi **Save**.
6. **Copia il Client ID e connettiti**  
   Apri la tua app in **Settings → Basic Information**, copia il **Client ID** di 32 caratteri (**non** il *Client Secret*!), incollalo nella schermata di accesso e tocca il pulsante per collegare Spotify.

---

### Risoluzione problemi (FAQ)
- **`redirect_uri: not matching configuration`**  
  Controlla in *Settings → Edit* della Spotify Dashboard che `spotifyexpressive://callback` sia tutto minuscolo, senza `/` finale, aggiunto con **Add** e salvato in basso con **Save**.
- **Errore di 32 caratteri esadecimali**  
  Controlla che non ci siano spazi extra e di aver incollato il **Client ID** (non il *Client Secret*).
- **App Remote non si collega subito**  
  Apri brevemente l'app ufficiale Spotify, verifica di aver effettuato l'accesso e avvia l'autorizzazione manuale **App Remote** dalle Impostazioni.

---

## Avviso legale

Expressify è un progetto indipendente e non ufficiale di terze parti, non affiliato con Spotify AB. "Spotify" è un marchio registrato di Spotify AB. L'app utilizza esclusivamente interfacce ufficiali Spotify (Web API e Android App Remote SDK) con autenticazione sicura OAuth 2.0 PKCE.
