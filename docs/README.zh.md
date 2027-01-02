<div align="center">

🌐 [English](../README.md) · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · [Português](README.pt.md) · [Italiano](README.it.md) · **中文** · [日本語](README.ja.md)

# Expressify

**采用 Material 3 Expressive 设计的原生 Android Spotify 客户端**

[![Platform](https://img.shields.io/badge/Android-12%20–%2017%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/Schnappi393/expressify/releases/latest)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4)](#功能特性)
[![Release](https://img.shields.io/badge/Version-v1.13.0-1DB954?logo=spotify&logoColor=white)](https://github.com/Schnappi393/expressify/releases/tag/v1.13.0)
[![Auth](https://img.shields.io/badge/Login-OAuth%202.0%20PKCE-blue)](#2-配置你自己的免费-spotify-client-id)
[![APK](https://img.shields.io/badge/APK-~17%20MB-orange)](https://github.com/Schnappi393/expressify/releases/latest)

[下载最新版本](https://github.com/Schnappi393/expressify/releases/latest) · [应用截图](#应用截图) · [功能特性](#功能特性) · [安装与配置](#安装与配置) · [版本记录](https://github.com/Schnappi393/expressify/releases)

</div>

> **多语言支持：** Expressify 原生支持**跟随系统、English、Deutsch、Español、Français、Português 和 Italiano** — 可在**设置**或**登录页**实时切换，无需重启应用（下方截图为英文界面）。

---

## Expressify 是什么？

**Expressify** 是一款使用 **Jetpack Compose** 和 **Material 3 Expressive** 构建的现代原生 Android Spotify 客户端。它将流畅的 120Hz 动效与专辑封面动态配色相结合，并提供实时同步歌词与离线翻译、4 款可配置桌面小组件、自定义均衡器、OLED 桌面时钟模式、本地智能歌单以及完整的歌单管理功能。

- **双引擎播放：** 通过官方 *Spotify App Remote SDK* 实现本地零延迟控制，并无缝回退到 *Spotify Web API*（支持电脑、音箱和智能手表的 Spotify Connect）。
- **突破 5 人限制：** 使用你自己的免费 Spotify Client ID（OAuth 2.0 PKCE，无需 Client Secret），任何人都可以长期自由使用。
- **小巧快速：** 经过 R8 优化的 `arm64-v8a` 发行版 APK（约 17 MB），内置应用内自动更新器。

---

## 应用截图

<table>
  <tr>
    <td align="center"><img src="../screenshots/home.png" width="250" alt="首页"/><br/><sub><b>首页与继续收听</b></sub></td>
    <td align="center"><img src="../screenshots/player.png" width="250" alt="全屏播放器"/><br/><sub><b>全屏播放器与可视化</b></sub></td>
    <td align="center"><img src="../screenshots/lyrics.png" width="250" alt="同步歌词"/><br/><sub><b>实时歌词与翻译</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../screenshots/library.png" width="250" alt="音乐库"/><br/><sub><b>音乐库、文件夹与排序</b></sub></td>
    <td align="center"><img src="../screenshots/design_studio.png" width="250" alt="设计工作室"/><br/><sub><b>设计工作室与图标</b></sub></td>
    <td align="center"><img src="../screenshots/login_setup.png" width="250" alt="登录与设置"/><br/><sub><b>登录与分步引导</b></sub></td>
  </tr>
</table>

---

## 功能特性

### 设计与 120Hz 体验
- **动态专辑主题：** 应用整体配色随当前专辑封面平滑渐变（深色、纯黑 OLED、浅色及跟随系统模式）。
- **设计工作室：** 实时预览、Material You、经典 Spotify 绿、可调封面形状及 **5 款自适应应用图标**。
- **流畅手势：** 120Hz 封面左右滑动切歌、全局右滑加入播放队列、Android 17 预测性返回手势及带回弹效果的滚动条。
- **OLED 桌面模式：** 纯黑 `#000000` 横屏桌面时钟，含音频可视化、60 秒防烧屏位移与自动隐藏控制栏。
- **平板与折叠屏适配：** 支持侧边导航栏与分屏布局。

### 播放、歌词与音效
- **0ms 乐观更新与即时切歌：** 点击播放/切歌即刻响应，并在歌曲接近结尾时进行预测性轮询，让封面、标题与歌词与音频同步切换。
- **实时歌词与离线翻译：** 支持逐字高亮同步歌词及 Google ML Kit 免费本地翻译（DE / EN / ES / FR / IT / PT / TR）。
- **5 段均衡器与自动设备配置：** 内置精致预设（Harman/IEM、Open-Back Warmth、人声/播客）、低音增强及按输出设备自动切换。
- **睡眠定时器渐弱：** 在最后 15、30 或 60 秒平滑降低音量，之后自动恢复音量。
- **Spotify Connect 中心：** 在手机、电脑、音箱和智能手表之间快速切换，支持实体音量键控制。
- **可选传感器手势：** 翻转暂停与摇晃切歌（3 档灵敏度）。

### 音乐库、歌单、播客与统计
- **歌单专业工具：** 新建歌单、编辑名称/简介/封面（Android 照片选择器）、拖拽排序、多选操作、去重以及复制/合并歌单。
- **排序与整理：** 支持按“最常收听”、最近播放、名称、曲目数或创建者排序；网格/列表视图、置顶歌单、本地文件夹、快速搜索与完整分页（支持 1,000+ 首歌曲）。
- **智能歌单与统计：** 本地生成 Mix（遗忘的最爱、年代、艺人）、Top 50 统计、Audio DNA 与每周回顾（7 天图表与收听时段热力图）。
- **恢复、导入与设计：** 将排序结果保存到 Spotify、查找已无法播放的歌曲、恢复歌单的早期版本、从文本/CSV 导入歌单并导出、播放整个文件夹、将播放队列存为歌单，以及设计专属封面。
- **片段循环、屏蔽列表与主屏幕：** 循环播放歌曲片段或自定义起止位置、屏蔽歌曲和艺人、为每个播客记住速度和片头、按年份和流派筛选搜索结果，并通过主屏幕图标或小组件播放歌单。
- **播客功能：** 章节跳转、倍速播放、进度记忆、新剧集通知，以及按当前秒数直达官方 App 的 **“在 Spotify 中打开视频”** 按钮。
- **分享卡片与歌曲信息：** 将歌词生成精美图片分享；查看制作人、词曲作者、厂牌、ISRC 与维基百科背景。

### 系统集成
- **5 款 Material 3 Expressive 桌面小组件：** 紧凑胶囊（3×1）、黑胶转盘（2×2）、播放卡片（4×2）与队列看板（4×3），含实时配置器；另有收藏歌单（4×2）。
- **快捷设置磁贴与音乐闹钟：** 下拉栏快速控制，用喜欢的音乐唤醒早晨。
- **应用内更新与诊断控制台：** 自动检测 GitHub Releases 新版本并附带“更新内容”面板。

---

## 安装与配置

### 环境要求
- **Android 12 及以上**（`minSdk 31`，`arm64-v8a`，支持 Android 12–17）
- 一个 **Spotify 账号**（推荐使用 *Spotify Premium* 以获得完整播放控制）
- *可选但推荐：* 安装官方 **Spotify 应用** 以使用本地 App Remote 控制与本机播放

---

### 1. 下载并安装 APK
1. 打开 **[Releases 页面](https://github.com/Schnappi393/expressify/releases/latest)** 并下载最新的 `Expressify-v*.apk`（约 17 MB）。
2. 点击已下载的 APK 文件。
3. 如系统提示，请允许浏览器或文件管理器 **“安装未知应用”**，然后点击 **安装**。
4. 打开 **Expressify**（后续更新可在设置中直接使用内置更新器）。

---

### 2. 配置你自己的免费 Spotify Client ID

> **为什么需要配置？** Spotify 将个人开发者应用限制为最多 5 位用户。使用你自己的免费 Client ID 即可永久无限制使用 Expressify——**不需要**付费计划、编程经验或 *Client Secret*。

首次配置仅需约 **2 分钟**（所有字段均可在应用内一键复制）：

1. **打开 Spotify Developer Dashboard 并登录**  
   在应用内点击按钮（或访问 [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard)），使用你的 Spotify 账号登录。
2. **创建新应用（`Create app`）**  
   点击 **Create app**，按以下示例填写基本信息：
   - **App name：** 例如 `Expressify`
   - **App description：** 例如 `Music player`
   - **Website：** 留空即可
3. **准确填入以下字段**

   | Spotify Dashboard 字段 | 准确数值 |
   | :--- | :--- |
   | **Redirect URI** | `spotifyexpressive://callback` |
   | **Android Package Name** | `com.spotify.expressive` |
   | **SHA-1 Fingerprint** | `71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12` |

   > **重要：** 填写 **Redirect URIs** 后，务必点击输入框右侧的 **Add**，确保 `spotifyexpressive://callback` 出现在下方列表中——**末尾不要加 `/`**，也**不要有多余空格**。
4. **勾选 API**  
   在 **"Which API/SDKs are you planning to use?"** 中勾选 **Web API** 与 **Android**（或 *Android SDK*）。
5. **同意条款并保存**  
   滚动到页面底部，勾选 **Developer Terms of Service**，点击 **Save**。
6. **复制 Client ID 并连接**  
   打开刚创建的应用，进入 **Settings → Basic Information**，复制 32 位的 **Client ID**（**不要**复制 *Client Secret*！），粘贴到应用登录界面并点击连接 Spotify。

---

### 常见问题（FAQ）
- **`redirect_uri: not matching configuration`**  
  请在 Spotify Dashboard 的 *Settings → Edit* 中确认 `spotifyexpressive://callback` 为全小写、末尾无 `/`、已点击 **Add** 添加，并在页面底部点击了 **Save**。
- **提示必须为 32 位十六进制字符**  
  请检查是否误复制了空格，或者是否粘贴成了 *Client Secret* 而非 *Client ID*。
- **App Remote 未立即连接**  
  先打开一次官方 Spotify 应用确认已登录，再前往 Expressify 的设置中手动授权 **App Remote**。

---

## 免责声明

Expressify 是一个独立的非官方第三方项目，与 Spotify AB 无任何关联。“Spotify”是 Spotify AB 的注册商标。本应用仅使用官方 Spotify 接口（Web API 与 Android App Remote SDK）以及安全的 OAuth 2.0 PKCE 授权方式。
