# Lumi

[![Build Lumi Android APK](https://github.com/retfarc86-ctrl/lumi/actions/workflows/android-build.yml/badge.svg)](https://github.com/retfarc86-ctrl/lumi/actions/workflows/android-build.yml)

**Android · Kotlin · Jetpack Compose · Material 3 · minSdk 24 / targetSdk 36**

スマホの中に住む、丸いデジタル生命体 **Lumi（ルミ）**。  
数値や管理 UI をそぎ落とした「非言語・引き算デザイン」のデジタルテラリウムで、ライブ壁紙や画面端からの「ひょっこり覗き」を通じて日常の中にそっと染み出す Android アプリです。

---

## コンセプト

- **見守る・触れる・眺める**: ステータスバーやカウントダウン、タスク管理ボタンを並べず、光・揺れ・音・触覚だけで存在感と状態が伝わるように設計しています。
- **開いていない時間も含めた同居**: ホーム画面のライブ壁紙や、許可したアプリを使っているときの画面端からの覗き込みなど、アプリ外でも静かに寄り添います。

---

## 主な特徴・体験

- **非言語デジタルテラリウム（Sanctuary）**  
  なでる・つつく・ガラスノック・長押しのおやつ・結露拭き・声掛けなど、直接触れ合う操作だけで関わります。時間帯（朝・昼・夕方・夜）、季節、現実の天気と連動して空や水滴・光が変化します。
- **光の線香（Incense of Light）**  
  数字やプログレスバーを一切出さない **25 分間** の静かな儀式です。Lumi が気分・天気・時間帯に合わせて棚から選んだ欠片を添えて斜めに線香を刺し、指先のぬくもり長押し（約 1 秒）で点火します。燃焼の進みと添えた欠片の色が、背景の水彩のにじみへとゆっくり満ちていきます。
- **落とし物の棚（Keepsake Shelf）**  
  Lumi がふとした瞬間に残していく 7 種の「光の欠片」を集められる棚です。1 粒ずつのタップだけでなく、指をすーっとなぞって風鈴や鉄琴のように連ねて奏でることができます。線香に添えても消費・削除されず、何度でも循環して楽しめます。
- **内面・記憶・成長・自律行動**  
  5 軸ムード、エピソード記憶、関わり方で育つクセ（Quirk）、成長段階を備え、その時々の状況や充電状態に応じて Lumi 自身が行動を選びます。Firebase AI（Gemini）による「潜在意識」フレーバーも備え、オフラインやタイムアウト時は静かにフォールバックします。
- **アプリの外への広がり**  
  ライブ壁紙（非表示時は描画を停止して省電力）、クイック設定タイル、ユーザー補助を使った「画面の外でひょっこり」に対応しています。
- **音と触覚の設計**  
  実サンプル音源（SoundPool）と連続 DSP 触覚オーディオ（AudioTrack）を組み合わせ、空間パンニング、夜間・灯り時の 65% 減衰、連続操作音と節目音の独立クールダウンによって心地よい静けさを保ちます。

---

## プライバシーへの配慮

- **許可アプリ限定**: 「画面の外でひょっこり」は、ユーザーが明示的に選んだアプリでのみ動作します。
- **画面テキスト非読み取り**: 覗き込み機能は画面上の文字や入力内容を一切読み取りません。
- **省電力設計**: ライブ壁紙は非表示時に描画ループを停止し、バッテリー消費を抑えます。
- **厳格なデータ隔離**: Cloud Firestore は [firestore.rules](firestore.rules) により認証済み本人の配下のみ読み書き可能とし、欠片の不変性・フィールド制約・サイズ上限を強制しています。

---

## 技術スタック

| 分類 | 採用技術 |
| --- | --- |
| UI / 描画 | Kotlin, Jetpack Compose, Material 3, Custom Canvas（描画ループ内の不要なアロケーションを抑制） |
| クラウド / AI | Firebase Authentication（Google Sign-In / Credential Manager）, Cloud Firestore, App Check, Firebase AI（Gemini） |
| ローカル保存 / OS 連携 | DataStore Preferences, `WallpaperService`, `AccessibilityService`, `TileService` |
| オーディオ / ハプティクス | `SoundPool`, `AudioTrack`（連続触覚 DSP）, 空間パンニング |
| テスト / CI | JUnit 4, Robolectric, Coroutines Test, `@firebase/rules-unit-testing`, GitHub Actions |

---

## ディレクトリ構成

```text
.
├── .github/workflows/
│   └── android-build.yml        # CI: ユニットテスト / Debug APK / 手動 Release ビルド
├── app/
│   ├── build.gradle.kts         # アプリ設定（minSdk 24 / targetSdk 36）
│   └── src/
│       ├── main/
│       │   ├── java/com/example/
│       │   │   ├── ambient/     # ライブ壁紙・クイック設定タイル・ひょっこり覗き
│       │   │   ├── data/        # モデル・Firestore Repository・光の線香状態機械・内面エンジン
│       │   │   ├── sensory/     # 音響・連続触覚DSP・実天気/環境監視・音声入力制御
│       │   │   ├── ui/
│       │   │   │   ├── auth/      # サインイン画面（Debug時はロゴ長押しでローカルゲスト起動）
│       │   │   │   ├── creature/  # テラリウム描画・物理演算・ジェスチャー・光の線香・欠片
│       │   │   │   ├── sanctuary/ # メイン画面・オーバーレイ・棚グリス制御・覗き設定
│       │   │   │   └── theme/     # カラー・タイポグラフィ・テーマ
│       │   │   └── viewmodel/   # ViewModel と機能別 Coordinator
│       │   └── res/             # 音源（raw）・フォント・アイコン・文字列・XML
│       ├── test/                # JVM / Robolectric ユニットテスト（52件）
│       └── androidTest/         # 実機/エミュレータ向けインストゥルメンテーションテスト
├── firebase.json                # Firestore ルール & Emulator 設定（port 8085）
├── firebase-blueprint.json      # Firestore データモデル定義
├── firestore.rules              # セキュリティルール（オーナー隔離・不変性・入力検証）
└── firestore.test.js            # Firestore セキュリティルール検証テスト
```

---

## ビルド・テスト手順

### 必要環境

- **JDK 21**
- **Android Studio**（Android SDK Platform **36.1** / Build-Tools **36.1.0**）

### 1. デバッグ署名キーの用意（初回のみ）

`app/build.gradle.kts` の `debugConfig` はリポジトリ直下の `debug.keystore` を参照します（Git 管理外）。手元でビルドする場合は以下のコマンドで作成してください。

```bash
keytool -genkeypair -noprompt \
  -keystore debug.keystore \
  -storepass android \
  -alias androiddebugkey \
  -keypass android \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

### 2. Firebase なしで体験する（ローカルゲストモード）

`app/google-services.json` がなくても `debug` ビルド・起動が可能です。  
デバッグビルドのサインイン画面で **ロゴを約 1.5 秒長押し** すると、クラウド接続不要のローカルゲストモード（`DebugGuestCompanionRepository`）でテラリウムを体験できます。

### 3. ビルド・テストコマンド

```bash
# JVM / Robolectric ユニットテスト（52件）
./gradlew :app:testDebugUnitTest

# Debug APK のビルド
./gradlew :app:assembleDebug
```

Firestore セキュリティルール（`firestore.rules`）は、Firestore Emulator（`127.0.0.1:8085`）起動下で `firestore.test.js`（`@firebase/rules-unit-testing`）から検証できます。

### 4. GitHub Actions で使う Secrets（任意）

通常プッシュ時の `build-debug`（ユニットテスト + Debug APK ビルド）は Secrets 未設定でも動作します。Firebase 連携や署名付きビルドを行う場合は **Settings → Secrets and variables → Actions** に登録してください。

| Secret 名 | 用途 |
| --- | --- |
| `GOOGLE_SERVICES_JSON` | `app/google-services.json` の内容（`GOOGLE_SERVICES_JSON_BASE64` も対応） |
| `DEBUG_KEYSTORE_BASE64` | Firebase 登録済み SHA-1 と一致する `debug.keystore` の Base64 |
| `KEYSTORE_BASE64` | リリース署名用アップロードキー（`workflow_dispatch` の `release` 時） |
| `STORE_PASSWORD` / `KEY_PASSWORD` | リリース署名キーのパスワード（`release` ビルド時） |

---

## クレジット

### 同梱フォント（`app/src/main/res/font/`）

- **M PLUS Rounded 1c**（SIL Open Font License 1.1）
- **Quicksand**（SIL Open Font License 1.1）

### 同梱音源の元素材（`app/src/main/res/raw/`）

一部の効果音 WAV は、以下の自由利用可能な実録音サンプルを加工・トリミングして作成しています。

- **University of Iowa Electronic Music Studios — Musical Instrument Samples (MIS) / Marimba**（Lawrence Fritts / [theremin.music.uiowa.edu/MIS.html](https://theremin.music.uiowa.edu/MIS.html)）— 制限なくあらゆるプロジェクトで利用可能（`lumi_marimba_warm_low.wav`, `lumi_marimba_warm_mid.wav`, `lumi_wood_pop.wav`）
- **VSCO 2 CE - Keys - Upright Piano** by `sgossner` / Versilian Studios（[Freesound Pack #21055](https://freesound.org/people/sgossner/packs/21055/)）— Creative Commons 0（CC0 1.0）（`lumi_tap_bright.wav`, `lumi_tap_soft.wav`）
- **Water (`Water drop 1.wav`)** by `deleted_user_2104797`（[Freesound Pack #10339](https://freesound.org/people/deleted_user_2104797/packs/10339/)）— Creative Commons 0（CC0 1.0）（`lumi_water_drop.wav`）

---

## 著作権・利用について

**All Rights Reserved（ライセンス未付与）**

本リポジトリはポートフォリオ・閲覧参考用として公開しているものです。上記クレジット記載の第三者素材を除き、ソースコード・デザイン・独自アセットの無断転載・再配布・改変公開・商用利用はご遠慮ください。
