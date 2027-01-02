<div align="center">

🌐 [English](../README.md) · [Deutsch](README.de.md) · **Español** · [Français](README.fr.md) · [Português](README.pt.md) · [Italiano](README.it.md) · [中文](README.zh.md) · [日本語](README.ja.md)

# Expressify

**Cliente nativo de Spotify para Android con diseño Material 3 Expressive**

[![Platform](https://img.shields.io/badge/Android-12%20–%2017%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/Schnappi393/expressify/releases/latest)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4)](#características)
[![Release](https://img.shields.io/badge/Version-v1.13.0-1DB954?logo=spotify&logoColor=white)](https://github.com/Schnappi393/expressify/releases/tag/v1.13.0)
[![Auth](https://img.shields.io/badge/Login-OAuth%202.0%20PKCE-blue)](#2-configurar-tu-propio-client-id-gratuito-de-spotify)
[![APK](https://img.shields.io/badge/APK-~17%20MB-orange)](https://github.com/Schnappi393/expressify/releases/latest)

[Descargar (Última versión)](https://github.com/Schnappi393/expressify/releases/latest) · [Capturas](#capturas-de-pantalla) · [Características](#características) · [Instalación](#instalación-y-configuración) · [Lanzamientos](https://github.com/Schnappi393/expressify/releases)

</div>

> **Soporte multilingüe:** Expressify incluye soporte nativo para **Sistema, English, Deutsch, Español, Français, Português e Italiano** — cambiable en vivo desde **Ajustes** o la pantalla de **inicio de sesión** sin reiniciar (las capturas se muestran en inglés).

---

## ¿Qué es Expressify?

**Expressify** es un cliente nativo moderno de Android para tu cuenta de Spotify, creado con **Jetpack Compose** y **Material 3 Expressive**. Combina animaciones fluidas a 120Hz y paletas de colores dinámicas basadas en la portada del álbum con funciones extra como letras sincronizadas en vivo con traducción sin conexión, 4 widgets configurables, ecualizador propio, modo OLED Desk, Smart Mixes y gestión completa de playlists.

- **Reproducción Dual-Engine:** Control local sin latencia mediante el *Spotify App Remote SDK* oficial con respaldo automático a la *Spotify Web API* (incluido Spotify Connect para PC, altavoces y reloj inteligente).
- **Sin límite de 5 usuarios:** Usa tu propio Client ID gratuito de Spotify (OAuth 2.0 PKCE, sin Client Secret) para usar la app permanentemente sin restricciones.
- **Compacta y rápida:** APK `arm64-v8a` optimizada con R8 (~17 MB) y actualizador automático integrado.

---

## Capturas de pantalla

<table>
  <tr>
    <td align="center"><img src="../screenshots/home.png" width="250" alt="Pantalla de inicio"/><br/><sub><b>Inicio y Seguir escuchando</b></sub></td>
    <td align="center"><img src="../screenshots/player.png" width="250" alt="Reproductor"/><br/><sub><b>Reproductor a pantalla completa</b></sub></td>
    <td align="center"><img src="../screenshots/lyrics.png" width="250" alt="Letras sincronizadas"/><br/><sub><b>Letras en vivo y traducción</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../screenshots/library.png" width="250" alt="Biblioteca"/><br/><sub><b>Biblioteca, carpetas y orden</b></sub></td>
    <td align="center"><img src="../screenshots/design_studio.png" width="250" alt="Estudio de diseño"/><br/><sub><b>Estudio de diseño e iconos</b></sub></td>
    <td align="center"><img src="../screenshots/login_setup.png" width="250" alt="Inicio de sesión"/><br/><sub><b>Login y guía paso a paso</b></sub></td>
  </tr>
</table>

---

## Características

### Diseño y experiencia a 120Hz
- **Temas dinámicos por álbum:** Los colores de toda la app cambian suavemente según la portada actual (Dark, OLED Black puro, Light y Sistema).
- **Estudio de diseño:** Vista previa en vivo, Material You, Spotify Classic Green, formas de portada configurables y **5 iconos adaptativos**.
- **Gestos fluidos:** Deslizar la portada a 120Hz para saltar, swipe-to-queue global, gesto atrás predictivo (Android 17) y barra de desplazamiento con rebote.
- **Modo OLED Desk:** Reloj horizontal en negro puro `#000000` con visualizador de audio, protección contra quemado cada 60 s y controles auto-ocultables.
- **Soporte para tabletas y plegables:** Diseños adaptativos con barra lateral y vista dividida.

### Reproducción, letras y audio
- **UI optimista de 0ms y cambio instantáneo:** Respuesta inmediata al reproducir/saltar y sondeo predictivo al final de la canción para sincronizar portada, título y letra con el audio.
- **Letras en vivo y traducción sin conexión:** Letras sincronizadas palabra por palabra y traducción local gratuita con Google ML Kit (DE / EN / ES / FR / IT / PT / TR).
- **Ecualizador de 5 bandas y perfiles automáticos:** Preajustes refinados (Harman/IEM, Open-Back Warmth, Vocal/Podcast), refuerzo de graves y cambio automático por salida de audio.
- **Temporizador con desvanecimiento suave:** Baja el volumen progresivamente en los últimos 15, 30 o 60 segundos y lo restaura después.
- **Spotify Connect Hub:** Cambia rápidamente entre teléfono, PC, altavoces y reloj inteligente con control desde los botones físicos de volumen.
- **Gestos por sensor (opcionales):** Voltear para pausar y agitar para saltar (3 niveles de sensibilidad).

### Biblioteca, playlists, podcasts y estadísticas
- **Herramientas avanzadas de playlists:** Crear playlists, editar nombre/descripción/portada (Android Photo Picker), reordenar arrastrando, selección múltiple, eliminar duplicados, duplicar y combinar playlists.
- **Organización:** Ordenar por más escuchadas, recientes, nombre, cantidad de canciones o creador; vista de cuadrícula/lista, fijar playlists, carpetas locales, búsqueda rápida y paginación completa (1.000+ canciones).
- **Smart Mixes y estadísticas:** Mezclas locales (Favoritos olvidados, Décadas, Artistas), Top 50, Audio DNA y resumen semanal con gráfico de 7 días y mapa de calor por horas.
- **Restaurar, importar y diseñar:** Guarda el orden en Spotify, encuentra canciones que ya no suenan, recupera versiones anteriores, importa playlists desde texto/CSV y expórtalas, reproduce carpetas enteras, guarda la cola como playlist y diseña tus propias portadas.
- **Bucles, bloqueo y pantalla de inicio:** Repite un fragmento o dale a una canción su propio inicio y final, bloquea canciones y artistas, recuerda la velocidad y la intro de cada pódcast, filtra la búsqueda por año y género e inicia playlists desde un icono o widget.
- **Podcasts:** Capítulos, velocidad de reproducción, progreso, notificaciones de nuevos episodios y botón **"Abrir vídeo en Spotify"** en el segundo exacto.
- **Tarjetas para compartir y créditos:** Comparte frases de letras como imagen; consulta productores, compositores, sello, ISRC e info de Wikipedia.

### Integración con el sistema
- **5 widgets Material 3 Expressive:** Compact Pill (3×1), Turntable/Vinyl (2×2), Player Card (4×2) y Expanded Queue (4×3) con configurador en vivo, además de Playlists favoritas (4×2).
- **Ajuste rápido y alarma musical:** Acceso directo desde el panel rápido y despertador con tu música.
- **Actualizador integrado y consola de diagnóstico:** Comprobación automática en GitHub Releases y pantalla "Novedades".

---

## Instalación y configuración

### Requisitos
- **Android 12 o superior** (`minSdk 31`, `arm64-v8a` — compatible de Android 12 a 17)
- Una **cuenta de Spotify** (*Spotify Premium* recomendado para control total de reproducción)
- *Opcional, recomendado:* La **app oficial de Spotify** para control local con App Remote y reproducción directa en el móvil

---

### 1. Descargar e instalar el APK
1. Abre la **[página de Releases](https://github.com/Schnappi393/expressify/releases/latest)** y descarga el último `Expressify-v*.apk` (~17 MB).
2. Toca el archivo APK descargado.
3. Si Android lo solicita, permite **"Instalar aplicaciones desconocidas"** para tu navegador o gestor de archivos y pulsa **Instalar**.
4. Abre **Expressify** (las futuras actualizaciones se instalan cómodamente desde el actualizador en Ajustes).

---

### 2. Configurar tu propio Client ID gratuito de Spotify

> **¿Por qué es necesario?** Spotify limita las apps personales de desarrollador a 5 usuarios. Con tu propio Client ID gratuito puedes usar Expressify sin límite y de forma permanente — **no** necesitas plan de pago, experiencia técnica ni **Client Secret**.

La configuración lleva unos **2 minutos** una sola vez (todos los valores se copian con 1 toque desde la app):

1. **Abre el Spotify Developer Dashboard e inicia sesión**  
   Pulsa el botón para abrir el panel en tu navegador (o visita [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard)) e inicia sesión con tu cuenta normal de Spotify.
2. **Crea una nueva app (`Create app`)**  
   Pulsa **Create app** y rellena los campos básicos:
   - **App name:** p. ej. `Expressify`
   - **App description:** p. ej. `Music player`
   - **Website:** déjalo vacío
3. **Introduce estos valores exactos**

   | Campo en Spotify Dashboard | Valor exacto |
   | :--- | :--- |
   | **Redirect URI** | `spotifyexpressive://callback` |
   | **Android Package Name** | `com.spotify.expressive` |
   | **SHA-1 Fingerprint** | `71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12` |

   > **Importante:** En **Redirect URIs**, pulsa siempre **Add** junto al campo para que `spotifyexpressive://callback` aparezca en la lista inferior — **sin `/` al final** y **sin espacios**.
4. **Activa las APIs**  
   En **"Which API/SDKs are you planning to use?"**, marca **Web API** y **Android** (o *Android SDK*).
5. **Acepta los términos y guarda**  
   Baja del todo, marca **Developer Terms of Service** y pulsa **Save**.
6. **Copia el Client ID y conéctate**  
   Abre tu app en **Settings → Basic Information**, copia el **Client ID** de 32 caracteres (**no** el *Client Secret*), pégalo en la pantalla de inicio de sesión y pulsa el botón para conectar con Spotify.

---

### Solución de problemas (FAQ)
- **`redirect_uri: not matching configuration`**  
  Revisa en *Settings → Edit* del Spotify Dashboard que `spotifyexpressive://callback` esté en minúsculas, sin `/` al final, añadido con **Add** y guardado abajo con **Save**.
- **Error de 32 caracteres hexadecimales**  
  Comprueba que no haya espacios adicionales y que hayas pegado el **Client ID** (no el *Client Secret*).
- **App Remote no se conecta de inmediato**  
  Abre brevemente la app oficial de Spotify, comprueba que hayas iniciado sesión y utiliza la autorización manual de **App Remote** en los Ajustes.

---

## Aviso legal

Expressify es un proyecto independiente y no oficial de terceros, sin afiliación con Spotify AB. "Spotify" es una marca registrada de Spotify AB. La aplicación utiliza únicamente las interfaces oficiales de Spotify (Web API y Android App Remote SDK) con autenticación segura OAuth 2.0 PKCE.
