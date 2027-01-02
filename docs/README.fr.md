<div align="center">

🌐 [English](../README.md) · [Deutsch](README.de.md) · [Español](README.es.md) · **Français** · [Português](README.pt.md) · [Italiano](README.it.md) · [中文](README.zh.md) · [日本語](README.ja.md)

# Expressify

**Client Spotify natif pour Android au design Material 3 Expressive**

[![Platform](https://img.shields.io/badge/Android-12%20–%2017%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/Schnappi393/expressify/releases/latest)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4)](#fonctionnalités)
[![Release](https://img.shields.io/badge/Version-v1.13.0-1DB954?logo=spotify&logoColor=white)](https://github.com/Schnappi393/expressify/releases/tag/v1.13.0)
[![Auth](https://img.shields.io/badge/Login-OAuth%202.0%20PKCE-blue)](#2-configurer-votre-propre-client-id-spotify-gratuit)
[![APK](https://img.shields.io/badge/APK-~17%20MB-orange)](https://github.com/Schnappi393/expressify/releases/latest)

[Télécharger (Dernière version)](https://github.com/Schnappi393/expressify/releases/latest) · [Captures](#captures-décran) · [Fonctionnalités](#fonctionnalités) · [Installation](#installation-et-configuration) · [Versions](https://github.com/Schnappi393/expressify/releases)

</div>

> **Support multilingue :** Expressify prend nativement en charge **Système, English, Deutsch, Español, Français, Português et Italiano** — modifiable en direct depuis les **Paramètres** ou l'écran de **connexion**, sans redémarrage (les captures ci-dessous sont en anglais).

---

## Qu'est-ce que Expressify ?

**Expressify** est un client Android natif moderne pour votre compte Spotify, développé avec **Jetpack Compose** et **Material 3 Expressive**. Il allie animations fluides 120Hz et palettes dynamiques extraites des pochettes à des fonctionnalités avancées : paroles synchronisées avec traduction hors ligne, 4 widgets configurables, égaliseur personnalisé, mode OLED Desk, Smart Mixes et gestion complète des playlists.

- **Lecture Dual-Engine :** Contrôle local sans latence via le *Spotify App Remote SDK* officiel avec repli fluide sur la *Spotify Web API* (incluant Spotify Connect pour PC, enceintes et montre connectée).
- **Sans limite de 5 utilisateurs :** Utilisez votre propre Client ID Spotify gratuit (OAuth 2.0 PKCE, sans Client Secret) pour profiter de l'app durablement sans restriction.
- **Compacte et rapide :** APK `arm64-v8a` optimisée avec R8 (~16 Mo) et mise à jour intégrée.

---

## Captures d'écran

<table>
  <tr>
    <td align="center"><img src="../screenshots/home.png" width="250" alt="Accueil"/><br/><sub><b>Accueil &amp; Reprendre</b></sub></td>
    <td align="center"><img src="../screenshots/player.png" width="250" alt="Lecteur"/><br/><sub><b>Lecteur plein écran &amp; visualiseur</b></sub></td>
    <td align="center"><img src="../screenshots/lyrics.png" width="250" alt="Paroles synchronisées"/><br/><sub><b>Paroles live &amp; traduction</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../screenshots/library.png" width="250" alt="Bibliothèque"/><br/><sub><b>Bibliothèque, dossiers &amp; tri</b></sub></td>
    <td align="center"><img src="../screenshots/design_studio.png" width="250" alt="Studio de design"/><br/><sub><b>Design Studio &amp; icônes</b></sub></td>
    <td align="center"><img src="../screenshots/login_setup.png" width="250" alt="Connexion"/><br/><sub><b>Connexion &amp; guide pas à pas</b></sub></td>
  </tr>
</table>

---

## Fonctionnalités

### Design & expérience 120Hz
- **Thème dynamique par album :** Les couleurs de toute l'app évoluent en douceur selon la pochette en cours (Dark, OLED Black pur, Light et Système).
- **Design Studio :** Aperçu en direct, Material You, Spotify Classic Green, formes de pochette personnalisables et **5 icônes adaptatives**.
- **Gestes fluides :** Balayage de la pochette à 120Hz pour passer un titre, swipe-to-queue global, retour prédictif (Android 17) et barre de défilement avec rebond.
- **Mode OLED Desk :** Horloge paysage noir pur `#000000` avec visualisation audio, protection anti-brûlure toutes les 60 s et commandes masquables automatiquement.
- **Tablettes & pliables :** Mises en page adaptatives avec barre de navigation latérale et écran partagé.

### Lecture, paroles & audio
- **UI optimiste 0ms & changement de piste instantané :** Réaction immédiate au lancement/saut et interrogation prédictive en fin de morceau pour synchroniser pochette, titre et paroles avec l'audio.
- **Paroles live & traduction hors ligne :** Synchronisation mot par mot et traduction locale gratuite via Google ML Kit (DE / EN / ES / FR / IT / PT / TR).
- **Égaliseur 5 bandes & profils auto :** Préréglages soignés (Harman/IEM, Open-Back Warmth, Vocal/Podcast), bass boost et changement automatique selon la sortie audio.
- **Minuterie de sommeil avec fondu :** Baisse progressive du volume pendant les 15, 30 ou 60 dernières secondes avec restauration automatique.
- **Spotify Connect Hub :** Bascule rapide entre smartphone, PC, enceintes et montre connectée avec gestion par les touches de volume.
- **Gestes par capteur (optionnels) :** Retourner pour mettre en pause et secouer pour passer (3 niveaux de sensibilité).

### Bibliothèque, playlists, podcasts & statistiques
- **Outils pro pour playlists :** Création, édition du nom/description/pochette (Android Photo Picker), réorganisation par glisser-déposer, sélection multiple, suppression des doublons, duplication et fusion.
- **Organisation :** Tri par les plus écoutés, récents, nom, nombre de titres ou créateur ; vue grille/liste, épinglage, dossiers locaux, recherche rapide et pagination complète (1 000+ titres).
- **Smart Mixes & statistiques :** Mix locaux (Favoris oubliés, Décennies, Artistes), Top 50, Audio DNA et bilan hebdomadaire avec graphique sur 7 jours et carte thermique horaire.
- **Restaurer, importer et créer :** Enregistrez un tri dans Spotify, repérez les titres devenus indisponibles, retrouvez des versions précédentes, importez des playlists depuis un texte/CSV et exportez-les, écoutez des dossiers entiers, enregistrez la file d’attente comme playlist et créez vos pochettes.
- **Boucles, blocage et écran d’accueil :** Répétez un extrait ou donnez à un titre son propre début et sa propre fin, bloquez des titres et des artistes, mémorisez la vitesse et l’intro de chaque podcast, filtrez la recherche par année et par genre et lancez des playlists depuis une icône ou un widget.
- **Podcasts :** Chapitres, vitesse de lecture, progression, notifications de nouveaux épisodes et bouton **« Ouvrir la vidéo dans Spotify »** à la seconde près.
- **Cartes à partager & crédits :** Partage de paroles en image stylisée ; producteurs, auteurs, label, ISRC et infos Wikipédia.

### Intégration système
- **5 widgets Material 3 Expressive :** Compact Pill (3×1), Turntable/Vinyl (2×2), Player Card (4×2) et Expanded Queue (4×3) avec configurateur en direct, ainsi que Playlists préférées (4×2).
- **Tuile Paramètres rapides & réveil musical :** Contrôle instantané depuis le panneau rapide et réveil en musique.
- **Mise à jour intégrée & console de diagnostic :** Vérification automatique via GitHub Releases et écran « Nouveautés ».

---

## Installation et configuration

### Prérequis
- **Android 12 ou plus récent** (`minSdk 31`, `arm64-v8a` — compatible Android 12 à 17)
- Un **compte Spotify** (*Spotify Premium* recommandé pour le contrôle complet)
- *Optionnel, recommandé :* L'**application officielle Spotify** pour App Remote et la lecture locale

---

### 1. Télécharger & installer l'APK
1. Ouvrez la **[page Releases](https://github.com/Schnappi393/expressify/releases/latest)** et téléchargez la dernière `Expressify-v*.apk` (~16 Mo).
2. Touchez le fichier APK téléchargé.
3. Si Android le demande, autorisez **« Installer des applications inconnues »** pour votre navigateur ou gestionnaire de fichiers puis touchez **Installer**.
4. Ouvrez **Expressify** (les prochaines mises à jour se font depuis l'outil intégré dans les Paramètres).

---

### 2. Configurer votre propre Client ID Spotify gratuit

> **Pourquoi est-ce nécessaire ?** Spotify limite les applications développeur personnelles à 5 utilisateurs. Avec votre propre Client ID gratuit, vous utilisez Expressify sans aucune limite — **sans** abonnement payant, **sans** compétences techniques et **sans** *Client Secret*.

La configuration prend environ **2 minutes** une seule fois (toutes les valeurs se copient en un clic depuis l'app) :

1. **Ouvrez le Spotify Developer Dashboard et connectez-vous**  
   Ouvrez le tableau de bord depuis l'app (ou sur [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard)) et connectez-vous avec votre compte Spotify habituel.
2. **Créez une nouvelle app (`Create app`)**  
   Cliquez sur **Create app** et remplissez les champs de base :
   - **App name :** ex. `Expressify`
   - **App description :** ex. `Music player`
   - **Website :** laisser vide
3. **Saisissez ces valeurs exactes**

   | Champ dans Spotify Dashboard | Valeur exacte |
   | :--- | :--- |
   | **Redirect URI** | `spotifyexpressive://callback` |
   | **Android Package Name** | `com.spotify.expressive` |
   | **SHA-1 Fingerprint** | `71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12` |

   > **Important :** Pour **Redirect URIs**, cliquez impérativement sur **Add** à côté du champ afin que `spotifyexpressive://callback` apparaisse dans la liste en dessous — **sans `/` final** et **sans espace**.
4. **Activez les API**  
   Dans **« Which API/SDKs are you planning to use? »**, cochez **Web API** et **Android** (ou *Android SDK*).
5. **Acceptez les conditions et enregistrez**  
   Descendez tout en bas, cochez **Developer Terms of Service** et cliquez sur **Save**.
6. **Copiez le Client ID & connectez-vous**  
   Ouvrez votre app dans **Settings → Basic Information**, copiez le **Client ID** de 32 caractères (**pas** le *Client Secret* !), collez-le dans l'app et touchez le bouton de connexion Spotify.

---

### Dépannage (FAQ)
- **`redirect_uri: not matching configuration`**  
  Vérifiez dans *Settings → Edit* du Spotify Dashboard que `spotifyexpressive://callback` est en minuscules, sans `/` final, ajouté via **Add** et enregistré en bas avec **Save**.
- **Erreur de longueur (32 caractères hexadécimaux)**  
  Vérifiez l'absence d'espaces superflus et que vous avez bien collé le **Client ID** (pas le *Client Secret*).
- **App Remote ne se connecte pas immédiatement**  
  Ouvrez brièvement l'app Spotify officielle, vérifiez que vous y êtes connecté, puis lancez l'autorisation manuelle **App Remote** dans les Paramètres.

---

## Avertissement

Expressify est un projet tiers indépendant et non officiel, sans affiliation avec Spotify AB. « Spotify » est une marque déposée de Spotify AB. L'application utilise exclusivement les interfaces officielles de Spotify (Web API et Android App Remote SDK) avec authentification sécurisée OAuth 2.0 PKCE.
