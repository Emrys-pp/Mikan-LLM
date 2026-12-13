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

在 Android 裝置上離線執行 GGUF 大模型：應用內對話、區域網路 OpenAI 相容 API，以及瀏覽器網頁對話。推論全部在裝置本地完成，不上傳任何內容。

- 引擎：[llama.cpp](https://github.com/ggml-org/llama.cpp)（MIT），透過 JNI 直連，不需 Python、不需 Termux。
- 介面：Kotlin + Jetpack Compose + Material 3，針對平板做了雙欄 / 側邊導覽適配。
- 測試機：小米平板 7（8 GB / arm64 / HyperOS 4），相容 Android 10+ 的 arm64 裝置。

## 截圖

| 對話 | 模型 | 區域網路介面 |
| --- | --- | --- |
| ![對話](../docs/screenshots/chat.png) | ![模型](../docs/screenshots/models.png) | ![API](../docs/screenshots/api.png) |

## 功能

| 能力 | 說明 |
| --- | --- |
| 本地推論 | llama.cpp 靜態編入 APK，含 armv8.2 dotprod/fp16 加速與 16 KB 頁對齊。 |
| 模型管理 | 7 個推薦模型一鍵下載（可續傳）、本機 GGUF 匯入、直鏈下載、HuggingFace 搜尋。 |
| 多模型切換 | 可同時存放多個模型隨時切換；記住上次使用的模型並自動載入。 |
| 對話 | 流式輸出、Markdown 渲染（程式碼區塊可複製）、停止 / 重新生成、工作階段持久化；每則回答顯示模型圖示、模型名、平均 tok/s 與即時 tok/s。 |
| 區域網路 API | OpenAI 相容：`/v1/chat/completions`（SSE 流式）、`/v1/completions`、`/v1/models`、`/health`。 |
| 網路搜尋 | 可選：擷取 Bing（無金鑰、中國可達）或自建 SearXNG，把摘要當參考資料餵給模型，回答附來源；API 帶 `web_search: true` 同樣生效。 |
| 網頁對話 | 開 `http://<本機 IP>:8080/` 即為聊天頁（內嵌單頁、不引 CDN）；`/docs` 為介面說明。 |
| 存取控制 | 可選 Bearer Token；埠號可改；前景服務常駐，鎖屏不掉線。 |
| 語音輸入 | 預設關閉（關掉就不載入語音庫）。開啟後按住麥克風說話、鬆手出字；系統辨識（聯網）優先，斷網自動切本地 whisper.cpp。語言自動偵測，中英混說不硬轉中文。 |
| 介面 | 跟隨系統 / 淺色 / 深色；手機底部導覽、平板側邊導覽，超寬螢幕常駐工作階段列表。 |

## 快速開始

1. 到 [Releases](https://github.com/Emrys-pp/Mikan-LLM/releases/latest) 下載最新 APK 安裝（需允許安裝未知來源應用）。
2. 開啟應用 → **模型** → 選一個推薦模型點下載（3B Q4 約 2 GB，多數機型跑得動）。
3. 下載完成自動載入，回到 **對話** 直接聊。
4. 要給其他應用呼叫：**介面** → 啟動服務，頁面會顯示 `http://<內網 IP>:8080/v1` 與二維碼。

## 從原始碼建置

> **先拉依賴。** `llama.cpp` 未隨倉庫分發，直接編譯會在 CMake 設定階段報
> `add_subdirectory given source ... /llama.cpp which is not an existing directory`。

在專案根目錄跑一次 `./scripts/fetch-deps.sh`（Git Bash / WSL / macOS / Linux 均可）。

```bash
# 需要 JDK 17、Android SDK 36、NDK 27.2.12479018、CMake 3.22.1
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./scripts/fetch-deps.sh        # 拉取 llama.cpp / whisper.cpp（約 170 MB，不進倉庫）
./gradlew :app:assembleRelease
# 產物：app/build/outputs/apk/release/app-release-unsigned.apk
```

> **Android Studio 注意。** 用 IDE 開啟時，在 **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** 選擇 JDK 17（或 21）；不要用 JDK 25。Gradle 8.14.x 最高支援到 JDK 24，選 JDK 25 會報 `Incompatible Gradle JVM version`。

首次編譯會連同 llama.cpp 一起編，4 核機器約 8–12 分鐘；之後 Kotlin 增量編譯約 1–2 分鐘。

## 維護說明

作者正在備戰 2027 年大學入學考試，專案更新可能會變慢，甚至暫停一段時間，敬請見諒。

## 授權

MIT，見 [LICENSE](LICENSE)。llama.cpp 同為 MIT，可自由商用與再分發。

完整中文文件（模型、語音輸入、網路搜尋、API 細節）見[主 README](../README.md)。
