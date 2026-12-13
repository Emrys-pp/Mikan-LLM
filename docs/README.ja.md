<p align="center">
  <a href="../README.md">简体中文</a> ·
  <a href="./README.zh-Hant.md">繁體中文</a> ·
  <a href="./README.en.md">English</a> ·
  <a href="./README.ja.md">日本語</a> ·
  <a href="./README.de.md">Deutsch</a> ·
  <a href="./README.fr.md">Français</a> ·
  <a href="./README.es.md">Español</a> ·
  <a href="./README.ru.md">Русский</a>
</p>

<h1 align="center">Mikan</h1>

<p align="center">
  <img src="../docs/screenshots/icon.png" width="110" alt="Mikan">
</p>

Android 端末で GGUF 大規模言語モデルをオフラインで実行します。アプリ内チャット、LAN 向け OpenAI 互換 API、ブラウザのウェブチャットを搭載。推論はすべて端末内で完結し、アップロードは行いません。

- エンジン：[llama.cpp](https://github.com/ggml-org/llama.cpp)（MIT）。JNI で接続し、Python や Termux は不要です。
- UI：Kotlin + Jetpack Compose + Material 3。タブレット向けに 2 カラム / サイドレールのレイアウトを調整しています。
- 動作確認機：Xiaomi Pad 7（8 GB / arm64 / HyperOS 4）。Android 10 以降の arm64 端末に対応します。

## スクリーンショット

| チャット | モデル | LAN API |
| --- | --- | --- |
| ![チャット](../docs/screenshots/chat.png) | ![モデル](../docs/screenshots/models.png) | ![API](../docs/screenshots/api.png) |

## 機能

| 機能 | 説明 |
| --- | --- |
| ローカル推論 | llama.cpp を APK に静的コンパイル。armv8.2 dotprod / fp16 加速と 16 KB ページアライメントに対応。 |
| モデル管理 | 推奨 7 モデルをワンタップでダウンロード（再開可）。ローカル GGUF の取り込み、URL 直結ダウンロード、HuggingFace 検索に対応。 |
| マルチモデル切替 | 複数モデルを保持して随時切替可能。最後に使ったモデルを記憶して自動読み込みします。 |
| チャット | ストリーミング出力、Markdown 描画（コードブロックをコピー可）、停止 / 再生成、セッション永続化。各回答にモデルアイコン名・平均 tok/s・リアルタイム tok/s を表示。 |
| LAN API | OpenAI 互換：`/v1/chat/completions`（SSE ストリーム）、`/v1/completions`、`/v1/models`、`/health`。 |
| ウェブ検索 | 任意選択。Bing（キー不要・中国から到達可）またはセルフホストの SearXNG を取得し、要約を参考資料としてモデルに渡し、回答に出典を付記します。API の `web_search: true` も同様に動作します。 |
| ウェブチャット | `http://<ローカル IP>:8080/` を開くとチャット画面です（埋め込み単一ページ・CDN 不使用）。`/docs` は API 説明です。 |
| アクセス制御 | 任意の Bearer トークン対応。ポート変更可。フォアグラウンドサービスが常駐し、ロック画面でも切断されません。 |
| 音声入力 | 既定でオフ（オフ時は音声ライブラリを読み込みません）。マイクを押して話し、離すと文字化け。システム認識（オンライン）優先、オフライン時はローカル whisper.cpp に切替。言語を自動検出し、中英混在の発話を無理に中国語に変換しません。 |
| 表示 | システム追従 / ライト / ダーク。スマホは下部ナビ、タブレットはサイドレール、超ワイド画面ではセッションリストを常駐表示。 |

## クイックスタート

1. [Releases](https://github.com/Emrys-pp/Mikan-LLM/releases/latest) から最新 APK をダウンロードしてインストール（提供元不明アプリのインストールを許可）。
2. アプリを開く → **モデル** → 推奨モデルを選んでダウンロード（3B Q4 は約 2 GB、多くの機種で動作します）。
3. ダウンロード後に自動読み込みされ、**チャット** で会話できます。
4. 他アプリから呼び出す場合：**API** → サービスを開始。画面に `http://<LAN IP>:8080/v1` と QR コードが表示されます。

## ソースからビルド

> **先に依存関係を取得してください。** `llama.cpp` はリポジトリに同梱されていないため、そのままビルドすると CMake 設定段階で
> `add_subdirectory given source ... /llama.cpp which is not an existing directory` エラーになります。

プロジェクトルートで `./scripts/fetch-deps.sh` を一度実行してください（Git Bash / WSL / macOS / Linux 対応）。

```bash
# JDK 17、Android SDK 36、NDK 27.2.12479018、CMake 3.22.1 が必要
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./scripts/fetch-deps.sh        # llama.cpp / whisper.cpp を取得（約 170 MB、コミットしません）
./gradlew :app:assembleRelease
# 出力：app/build/outputs/apk/release/app-release-unsigned.apk
```

> **Android Studio メモ。** IDE で開く場合、**Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** を JDK 17（または 21）に設定してください。JDK 25 は使わないでください。Gradle 8.14.x は JDK 24 まで対応しており、JDK 25 を選ぶと `Incompatible Gradle JVM version` が出ます。

初回ビルドは llama.cpp も一緒にコンパイルするため、4 コア機で 8–12 分程度。以降の Kotlin インクリメンタルビルドは 1–2 分程度です。

## メンテナンスについて

作者は 2027 年の大学入学共通試験に向けて準備中です。そのため開発が遅くなったり、一時的に止まることがあります。ご了承ください。

## ライセンス

MIT — [LICENSE](LICENSE) を参照。llama.cpp も MIT で、自由に利用・再配布できます。

モデル・音声入力・ウェブ検索・API の詳細なドキュメントは[メイン README](../README.md)（中国語）をご覧ください。
