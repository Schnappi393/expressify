<div align="center">

🌐 [English](../README.md) · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · **Português** · [Italiano](README.it.md) · [中文](README.zh.md) · [日本語](README.ja.md)

# Expressify

**Cliente nativo do Spotify para Android com design Material 3 Expressive**

[![Platform](https://img.shields.io/badge/Android-12%20–%2017%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/Schnappi393/expressify/releases/latest)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4)](#recursos)
[![Release](https://img.shields.io/badge/Version-v1.13.0-1DB954?logo=spotify&logoColor=white)](https://github.com/Schnappi393/expressify/releases/tag/v1.13.0)
[![Auth](https://img.shields.io/badge/Login-OAuth%202.0%20PKCE-blue)](#2-configurar-seu-próprio-client-id-gratuito-do-spotify)
[![APK](https://img.shields.io/badge/APK-~17%20MB-orange)](https://github.com/Schnappi393/expressify/releases/latest)

[Baixar (Última versão)](https://github.com/Schnappi393/expressify/releases/latest) · [Capturas](#capturas-de-tela) · [Recursos](#recursos) · [Instalação](#instalação-e-configuração) · [Versões](https://github.com/Schnappi393/expressify/releases)

</div>

> **Suporte a vários idiomas:** O Expressify oferece suporte nativo a **Sistema, English, Deutsch, Español, Français, Português e Italiano** — alterne ao vivo nas **Configurações** ou na tela de **login**, sem reiniciar (as capturas abaixo estão em inglês).

---

## O que é o Expressify?

O **Expressify** é um cliente nativo moderno para Android feito para a sua conta do Spotify com **Jetpack Compose** e **Material 3 Expressive**. Ele combina animações fluidas a 120Hz e cores dinâmicas extraídas da capa do álbum com recursos extras como letras sincronizadas com tradução offline, 4 widgets configuráveis, equalizador próprio, modo OLED Desk, Smart Mixes e gerenciamento completo de playlists.

- **Reprodução Dual-Engine:** Controle local sem latência via *Spotify App Remote SDK* oficial com fallback automático para a *Spotify Web API* (incluindo Spotify Connect para PC, caixas de som e smartwatch).
- **Sem limite de 5 usuários:** Use seu próprio Client ID gratuito do Spotify (OAuth 2.0 PKCE, sem Client Secret) para usar o app permanentemente sem restrições.
- **Compacto e rápido:** APK `arm64-v8a` otimizado com R8 (~17 MB) e atualizador automático integrado.

---

## Capturas de tela

<table>
  <tr>
    <td align="center"><img src="../screenshots/home.png" width="250" alt="Tela inicial"/><br/><sub><b>Início e Continuar ouvindo</b></sub></td>
    <td align="center"><img src="../screenshots/player.png" width="250" alt="Player"/><br/><sub><b>Player em tela cheia e visualizador</b></sub></td>
    <td align="center"><img src="../screenshots/lyrics.png" width="250" alt="Letras sincronizadas"/><br/><sub><b>Letras ao vivo e tradução</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../screenshots/library.png" width="250" alt="Biblioteca"/><br/><sub><b>Biblioteca, pastas e ordenação</b></sub></td>
    <td align="center"><img src="../screenshots/design_studio.png" width="250" alt="Design Studio"/><br/><sub><b>Design Studio e ícones</b></sub></td>
    <td align="center"><img src="../screenshots/login_setup.png" width="250" alt="Login"/><br/><sub><b>Login e guia passo a passo</b></sub></td>
  </tr>
</table>

---

## Recursos

### Design e experiência a 120Hz
- **Temas dinâmicos por álbum:** As cores de todo o app mudam suavemente conforme a capa atual (Dark, Pure OLED Black, Light e Sistema).
- **Design Studio:** Pré-visualização ao vivo, Material You, Spotify Classic Green, formatos de capa personalizáveis e **5 ícones adaptativos**.
- **Gestos fluidos:** Deslize a capa a 120Hz para pular faixas, swipe-to-queue global, gesto voltar preditivo (Android 17) e barra de rolagem com efeito bounce.
- **Modo OLED Desk:** Relógio em paisagem preto puro `#000000` com visualização de áudio, proteção contra burn-in a cada 60 s e controles que se ocultam automaticamente.
- **Suporte a tablets e dobráveis:** Layouts adaptativos com barra lateral e tela dividida.

### Reprodução, letras e áudio
- **UI otimista de 0ms e troca instantânea:** Resposta imediata ao tocar/pular e polling preditivo no fim da faixa para trocar capa, título e letra junto com o áudio.
- **Letras ao vivo e tradução offline:** Letras sincronizadas palavra por palavra e tradução local gratuita com Google ML Kit (DE / EN / ES / FR / IT / PT / TR).
- **Equalizador de 5 bandas e perfis automáticos:** Predefinições refinadas (Harman/IEM, Open-Back Warmth, Vocal/Podcast), reforço de graves e troca automática por saída de áudio.
- **Sleep Timer com fade-out suave:** Reduz gradualmente o volume nos últimos 15, 30 ou 60 segundos e restaura o volume depois.
- **Spotify Connect Hub:** Troca rápida entre celular, PC, caixas de som e smartwatch com controle pelos botões físicos de volume.
- **Gestos por sensor (opcionais):** Virar para pausar e agitar para pular (3 níveis de sensibilidade).

### Biblioteca, playlists, podcasts e estatísticas
- **Ferramentas avançadas de playlists:** Criar playlists, editar nome/descrição/capa (Android Photo Picker), reordenar arrastando, seleção múltipla, remover duplicadas, duplicar e mesclar playlists.
- **Organização:** Ordenar por mais ouvidas, recentes, nome, número de músicas ou criador; visualização em grade/lista, fixar playlists, pastas locais, busca rápida e paginação completa (1.000+ músicas).
- **Smart Mixes e estatísticas:** Mixes locais (Favoritos esquecidos, Décadas, Artistas), Top 50, Audio DNA e resumo semanal com gráfico de 7 dias e mapa de calor por horário.
- **Restaurar, importar e criar:** Salve a ordem no Spotify, encontre músicas que não tocam mais, recupere versões anteriores, importe playlists de texto/CSV e exporte-as, toque pastas inteiras, salve a fila como playlist e crie suas próprias capas.
- **Loops, bloqueio e tela inicial:** Repita um trecho ou dê a uma música seu próprio início e fim, bloqueie músicas e artistas, lembre a velocidade e a introdução de cada podcast, filtre a busca por ano e gênero e comece playlists por um ícone ou widget.
- **Podcasts:** Capítulos, velocidade de reprodução, progresso, notificações de novos episódios e botão **"Abrir vídeo no Spotify"** no segundo exato.
- **Cartões de compartilhamento e créditos:** Compartilhe trechos de letras como imagem; veja produtores, compositores, gravadora, ISRC e dados da Wikipédia.

### Integração com o sistema
- **5 widgets Material 3 Expressive:** Compact Pill (3×1), Turntable/Vinyl (2×2), Player Card (4×2) e Expanded Queue (4×3) com configurador ao vivo, além de Playlists favoritas (4×2).
- **Atalho rápido e alarme musical:** Controle direto pelas Configurações Rápidas e acorde com sua música favorita.
- **Atualizador integrado e console de diagnóstico:** Verificação automática no GitHub Releases e tela "Novidades".

---

## Instalação e configuração

### Requisitos
- **Android 12 ou superior** (`minSdk 31`, `arm64-v8a` — compatível com Android 12 a 17)
- Uma **conta do Spotify** (*Spotify Premium* recomendado para controle total)
- *Opcional, recomendado:* O **app oficial do Spotify** para App Remote e reprodução local no celular

---

### 1. Baixar e instalar o APK
1. Acesse a **[página de Releases](https://github.com/Schnappi393/expressify/releases/latest)** e baixe o último `Expressify-v*.apk` (~17 MB).
2. Toque no arquivo APK baixado.
3. Se o Android solicitar, permita **"Instalar apps desconhecidos"** para o seu navegador ou gerenciador de arquivos e toque em **Instalar**.
4. Abra o **Expressify** (futuras atualizações podem ser feitas pelo atualizador integrado nas Configurações).

---

### 2. Configurar seu próprio Client ID gratuito do Spotify

> **Por que isso é necessário?** O Spotify limita apps pessoais de desenvolvedor a 5 usuários. Com seu próprio Client ID gratuito você usa o Expressify sem limite e para sempre — **não** precisa de plano pago, conhecimento técnico nem *Client Secret*.

A configuração leva cerca de **2 minutos** uma única vez (todos os valores podem ser copiados com 1 toque dentro do app):

1. **Abra o Spotify Developer Dashboard e faça login**  
   Abra o painel pelo botão do app (ou acesse [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard)) e entre com sua conta normal do Spotify.
2. **Crie um novo app (`Create app`)**  
   Clique em **Create app** e preencha os campos básicos:
   - **App name:** ex. `Expressify`
   - **App description:** ex. `Music player`
   - **Website:** deixe em branco
3. **Insira estes valores exatos**

   | Campo no Spotify Dashboard | Valor exato |
   | :--- | :--- |
   | **Redirect URI** | `spotifyexpressive://callback` |
   | **Android Package Name** | `com.spotify.expressive` |
   | **SHA-1 Fingerprint** | `71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12` |

   > **Importante:** Em **Redirect URIs**, clique obrigatoriamente em **Add** ao lado do campo para que `spotifyexpressive://callback` apareça na lista abaixo — **sem `/` no final** e **sem espaços**.
4. **Ative as APIs**  
   Em **"Which API/SDKs are you planning to use?"**, marque **Web API** e **Android** (ou *Android SDK*).
5. **Aceite os termos e salve**  
   Role até o final, marque **Developer Terms of Service** e clique em **Save**.
6. **Copie o Client ID e conecte**  
   Abra seu app em **Settings → Basic Information**, copie o **Client ID** de 32 caracteres (**não** o *Client Secret*!), cole na tela de login e toque para conectar com o Spotify.

---

### Solução de problemas (FAQ)
- **`redirect_uri: not matching configuration`**  
  Verifique em *Settings → Edit* no Spotify Dashboard se `spotifyexpressive://callback` está em minúsculas, sem `/` no final, adicionado com **Add** e salvo lá embaixo com **Save**.
- **Erro de 32 caracteres hexadecimais**  
  Verifique se não há espaços extras e se você colou o **Client ID** (e não o *Client Secret*).
- **App Remote não conecta na hora**  
  Abra o app oficial do Spotify uma vez, confirme que está logado e acione a autorização manual do **App Remote** nas Configurações.

---

## Aviso legal

Expressify é um projeto independente e não oficial de terceiros, sem vínculo com a Spotify AB. "Spotify" é uma marca registrada da Spotify AB. O aplicativo utiliza exclusivamente interfaces oficiais do Spotify (Web API e Android App Remote SDK) com autenticação segura OAuth 2.0 PKCE.
