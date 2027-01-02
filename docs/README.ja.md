<div align="center">

🌐 [English](../README.md) · [Deutsch](README.de.md) · [Español](README.es.md) · [Français](README.fr.md) · [Português](README.pt.md) · [Italiano](README.it.md) · [中文](README.zh.md) · **日本語**

# Expressify

**Material 3 Expressive デザインのネイティブ Android 用 Spotify クライアント**

[![Platform](https://img.shields.io/badge/Android-12%20–%2017%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/Schnappi393/expressify/releases/latest)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-6750A4)](#主な機能)
[![Release](https://img.shields.io/badge/Version-v1.13.0-1DB954?logo=spotify&logoColor=white)](https://github.com/Schnappi393/expressify/releases/tag/v1.13.0)
[![Auth](https://img.shields.io/badge/Login-OAuth%202.0%20PKCE-blue)](#2-無料の独自-spotify-client-id-を設定する)
[![APK](https://img.shields.io/badge/APK-~17%20MB-orange)](https://github.com/Schnappi393/expressify/releases/latest)

[最新リリースをダウンロード](https://github.com/Schnappi393/expressify/releases/latest) · [スクリーンショット](#スクリーンショット) · [主な機能](#主な機能) · [インストール](#インストールと初期設定) · [リリース一覧](https://github.com/Schnappi393/expressify/releases)

</div>

> **多言語対応:** Expressify は **システム設定・English・Deutsch・Español・Français・Português・Italiano** にネイティブ対応しています。再起動なしで**設定**または**ログイン画面**からリアルタイムに切り替え可能です（下記スクリーンショットは英語表示）。

---

## Expressify とは？

**Expressify** は、**Jetpack Compose** と **Material 3 Expressive** で構築されたモダンなネイティブ Android 用 Spotify クライアントです。滑らかな 120Hz アニメーションとアルバムジャケットに応じた動的カラーテーマに加え、オフライン翻訳対応の同期歌詞、4 種類のカスタマイズ可能なホーム画面ウィジェット、イコライザー、OLED デスクモード、ローカルスマートミックス、充実したプレイリスト管理機能を備えています。

- **デュアルエンジン再生:** 公式 *Spotify App Remote SDK* による低遅延ローカル制御と *Spotify Web API* のシームレスなフォールバック（PC・スピーカー・スマートウォッチとの Spotify Connect に対応）。
- **5 ユーザー制限なし:** ご自身の無料 Spotify Client ID（OAuth 2.0 PKCE・Client Secret 不要）を使うことで、制限なくずっと利用できます。
- **軽量・高速:** R8 最適化済みの `arm64-v8a` APK（約 17 MB）と内蔵アップデータを搭載。

---

## スクリーンショット

<table>
  <tr>
    <td align="center"><img src="../screenshots/home.png" width="250" alt="ホーム画面"/><br/><sub><b>ホーム・続きを聴く</b></sub></td>
    <td align="center"><img src="../screenshots/player.png" width="250" alt="プレーヤー"/><br/><sub><b>フルスクリーンプレーヤー</b></sub></td>
    <td align="center"><img src="../screenshots/lyrics.png" width="250" alt="同期歌詞"/><br/><sub><b>同期歌詞・翻訳</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../screenshots/library.png" width="250" alt="ライブラリ"/><br/><sub><b>ライブラリ・フォルダ・並び替え</b></sub></td>
    <td align="center"><img src="../screenshots/design_studio.png" width="250" alt="デザインスタジオ"/><br/><sub><b>デザインスタジオ・アイコン</b></sub></td>
    <td align="center"><img src="../screenshots/login_setup.png" width="250" alt="ログインと設定"/><br/><sub><b>ログイン・手順ガイド</b></sub></td>
  </tr>
</table>

---

## 主な機能

### デザイン・120Hz 体験
- **動的アルバムテーマ:** 再生中のジャケットから抽出したカラーパレットへアプリ全体が滑らかに変化（ダーク／ピュア OLED ブラック／ライト／システム連動）。
- **デザインスタジオ:** ライブプレビュー、Material You、Spotify クラシックグリーン、ジャケット形状、**5 種類のアダプティブアイコン**。
- **快適なジェスチャー:** 120Hz ジャケットスワイプで曲送り、どこからでもスワイプでキュー追加、予測型戻るジェスチャー（Android 17）、バウンス付きスクロールバー。
- **OLED デスクモード:** 完全な黒 `#000000` の横向きデスククロック、オーディオビジュアライザー、60 秒ごとの焼き付き防止、自動非表示コントロール。
- **タブレット・折りたたみ端末対応:** ナビゲーションレールと分割表示レイアウト。

### 再生・歌詞・オーディオ
- **0ms オプティミスティック UI & 高速曲切り替え:** 再生・スキップ時の即時表示と曲終盤の予測ポーリングにより、ジャケット・曲名・歌詞が音声とほぼ同時に切り替わります。
- **ライブ同期歌詞 & オフライン翻訳:** 単語単位のハイライトと Google ML Kit による無料ローカル翻訳（DE / EN / ES / FR / IT / PT / TR）。
- **5 バンドイコライザー & 自動プロファイル:** Harman/IEM・Open-Back Warmth・Vocal/Podcast などのプリセット、バスブースト、出力デバイスごとの自動切替。
- **フェードアウト付きスリープタイマー:** 終了前 15 / 30 / 60 秒で音量を徐々に下げ、再開時に自動で復元。
- **Spotify Connect ハブ:** スマホ・PC・スピーカー・スマートウォッチ間を素早く切替（物理音量キー対応）。
- **センサー操作（任意）:** 裏返して一時停止・振ってスキップ（3 段階感度）。

### ライブラリ・プレイリスト・ポッドキャスト・統計
- **プレイリスト高度編集:** 新規作成、名前・説明・カバー編集（Android Photo Picker）、ドラッグ＆ドロップ並び替え、複数選択、重複削除、複製・統合。
- **整理・並び替え:** 「よく聴く曲」・最近再生・名前・曲数・作成者順、グリッド／リスト切替、ピン留め、ローカルフォルダ、高速検索、1,000 曲以上の完全ページネーション。
- **スマートミックス & 統計:** ローカルミックス（懐かしいお気に入り・年代・アーティスト）、Top 50、Audio DNA、7 日間チャートと時間帯ヒートマップ付き週間レポート。
- **復元・インポート・デザイン:** 並び替えを Spotify に保存、再生できなくなった曲の検出、以前の状態の復元、テキスト／CSV からのインポートとエクスポート、フォルダ単位の再生、再生キューのプレイリスト保存、オリジナルカバーの作成。
- **区間リピート・ブロックリスト・ホーム画面:** 曲の一部をリピート、曲ごとの開始・終了位置の設定、曲やアーティストのブロック、ポッドキャストごとの速度とイントロの記憶、年とジャンルによる検索の絞り込み、ホーム画面のアイコンやウィジェットからのプレイリスト再生。
- **ポッドキャスト:** チャプター、再生速度、進捗管理、新着通知、再生位置そのままの **「Spotify で動画を開く」** ボタン。
- **シェアカード & 楽曲クレジット:** 歌詞を画像カードとして共有。プロデューサー、作曲者、レーベル、ISRC、Wikipedia 情報を表示。

### システム連携
- **5 種類の Material 3 Expressive ウィジェット:** Compact Pill (3×1)、Turntable/Vinyl (2×2)、Player Card (4×2)、Expanded Queue (4×3) とライブ設定画面、お気に入りプレイリスト (4×2)。
- **クイック設定タイル & ミュージックアラーム:** 通知シェードからの即時操作とお気に入りの曲での目覚まし。
- **アプリ内アップデータ & 診断コンソール:** GitHub Releases からの自動更新確認と「新機能」シート。

---

## インストールと初期設定

### 動作要件
- **Android 12 以降**（`minSdk 31`、`arm64-v8a` — Android 12〜17 対応）
- **Spotify アカウント**（フル再生制御には *Spotify Premium* を推奨）
- *任意（推奨）:* ローカル再生・App Remote 制御用の公式 **Spotify アプリ**

---

### 1. APK のダウンロードとインストール
1. **[Releases ページ](https://github.com/Schnappi393/expressify/releases/latest)** から最新の `Expressify-v*.apk`（約 17 MB）をダウンロードします。
2. ダウンロードした APK ファイルをタップします。
3. 確認が表示されたら、ブラウザまたはファイルマネージャの **「この提供元のアプリを許可」** をオンにし、**インストール**をタップします。
4. **Expressify** を開きます（以降の更新は設定内のアップデータから行えます）。

---

### 2. 無料の独自 Spotify Client ID を設定する

> **なぜ必要なのですか？** Spotify は個人の開発者アプリを最大 5 ユーザーまでに制限しています。ご自身の無料 Client ID を設定すれば、制限なく永続的に利用できます。有料プラン・専門知識・**Client Secret** は一切不要です。

初回のみ約 **2 分**で完了します（各値はアプリ内から 1 タップでコピーできます）:

1. **Spotify Developer Dashboard を開いてログイン**  
   アプリ内のボタン（または [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard)）から開き、普段の Spotify アカウントでログインします。
2. **新しいアプリを作成（`Create app`）**  
   **Create app** をクリックし、基本項目を入力します：
   - **App name:** 例：`Expressify`
   - **App description:** 例：`Music player`
   - **Website:** 空欄のままでOK
3. **以下の値を正確に入力**

   | Spotify Dashboard の項目 | 正確な値 |
   | :--- | :--- |
   | **Redirect URI** | `spotifyexpressive://callback` |
   | **Android Package Name** | `com.spotify.expressive` |
   | **SHA-1 Fingerprint** | `71:43:12:29:8D:36:66:91:ED:F3:BF:A8:F6:8D:AD:D3:C9:5D:E8:12` |

   > **重要:** **Redirect URIs** は入力後、横の **Add** を必ずクリックして下のリストに追加してください。**末尾の `/` や空白は入れないでください。**
4. **API を有効化**  
   **"Which API/SDKs are you planning to use?"** で **Web API** と **Android**（または *Android SDK*）にチェックを入れます。
5. **規約に同意して保存**  
   ページ下部までスクロールし、**Developer Terms of Service** にチェックを入れて **Save** をクリックします。
6. **Client ID をコピーして接続**  
   作成したアプリの **Settings → Basic Information** を開き、32 文字の **Client ID**（*Client Secret* ではありません！）をコピーしてアプリのログイン画面に貼り付け、Spotify と接続します。

---

### トラブルシューティング（FAQ）
- **`redirect_uri: not matching configuration`**  
  Spotify Dashboard の *Settings → Edit* で `spotifyexpressive://callback` が小文字・末尾 `/` なし・**Add** で追加済み・最下部の **Save** で保存済みか確認してください。
- **「32 文字の 16 進数」とエラーが出る**  
  前後の空白が入っていないか、*Client Secret* ではなく **Client ID** を貼り付けているか確認してください。
- **App Remote がすぐ繋がらない**  
  公式 Spotify アプリを一度開いてログイン状態を確認したうえで、Expressify の設定から手動で **App Remote 認証** を実行してください。

---

## 免責事項

Expressify は独立した非公式のサードパーティプロジェクトであり、Spotify AB とは一切関係ありません。「Spotify」は Spotify AB の登録商標です。本アプリは公式の Spotify インターフェース（Web API および Android App Remote SDK）と安全な OAuth 2.0 PKCE 認証のみを使用しています。
