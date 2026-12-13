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

Run GGUF large language models offline on your Android device: in-app chat, an
OpenAI-compatible LAN API, and a browser web chat. All inference runs locally on
the device; nothing is uploaded.

- Engine: [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT), connected over JNI — no Python, no Termux.
- UI: Kotlin + Jetpack Compose + Material 3, with a two-pane / side-rail layout adapted for tablets.
- Tested on a Xiaomi Pad 7 (8 GB / arm64 / HyperOS 4); works on Android 10+ arm64 devices.

## Screenshots

| Chat | Models | LAN API |
| --- | --- | --- |
| ![Chat](../docs/screenshots/chat.png) | ![Models](../docs/screenshots/models.png) | ![API](../docs/screenshots/api.png) |

## Features

| Capability | Description |
| --- | --- |
| Local inference | llama.cpp compiled statically into the APK, with armv8.2 dotprod/fp16 acceleration and 16 KB page alignment. |
| Model management | One-tap download of 7 recommended models (resumable), local GGUF import, direct-link download, HuggingFace search. |
| Multi-model switching | Keep several models on disk and switch anytime; the last model is remembered and auto-loaded. |
| Chat | Streaming output, Markdown rendering (copyable code blocks), stop/regenerate, persistent sessions; each reply shows a model icon, model name, average tok/s and live tok/s. |
| LAN API | OpenAI-compatible: `/v1/chat/completions` (SSE streaming), `/v1/completions`, `/v1/models`, `/health`. |
| Web search | Optional: fetch Bing (no key, reachable in China) or a self-hosted SearXNG, feed snippets to the model as references, and cite sources in the answer. `web_search: true` in the API body works the same way. |
| Web chat | Open `http://<local-IP>:8080/` for the chat page (embedded single page, no CDN); `/docs` is the API description. |
| Access control | Optional Bearer token; configurable port; foreground service keeps the session alive on the lock screen. |
| Voice input | Off by default (the voice library is not even loaded when disabled). Hold the mic to speak, release to output; system recognition (online) first, falling back to local whisper.cpp offline. Language is auto-detected; mixed Chinese–English speech is not forced to Chinese. |
| Interface | Follow system / light / dark; bottom navigation on phones, side rail on tablets, persistent conversation list on ultra-wide screens. |

## Quick start

1. Download the latest APK from [Releases](https://github.com/Emrys-pp/Mikan-LLM/releases/latest) and install it (allow installing unknown sources).
2. Open the app → **Models** → pick a recommended model and tap download (a 3B Q4 is about 2 GB and runs on most devices).
3. It loads automatically after download; go to **Chat** and talk.
4. To call it from another app: **API** → start the service; the page shows `http://<LAN-IP>:8080/v1` and a QR code.

## Build from source

> **Fetch dependencies first.** `llama.cpp` is not shipped in the repo; compiling directly fails at CMake configuration with
> `add_subdirectory given source ... /llama.cpp which is not an existing directory`.

Run `./scripts/fetch-deps.sh` once at the project root (Git Bash / WSL / macOS / Linux).

```bash
# Requires JDK 17, Android SDK 36, NDK 27.2.12479018, CMake 3.22.1
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./scripts/fetch-deps.sh        # fetch llama.cpp / whisper.cpp (~170 MB, not committed)
./gradlew :app:assembleRelease
# Output: app/build/outputs/apk/release/app-release-unsigned.apk
```

> **Android Studio note.** If opening the project in the IDE, set **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** to JDK 17 (or 21); do not use JDK 25. Gradle 8.14.x supports up to JDK 24 — selecting JDK 25 raises `Incompatible Gradle JVM version`.

The first build compiles llama.cpp together, about 8–12 minutes on a 4-core machine; later Kotlin incremental builds take 1–2 minutes.

## Maintenance note

The author is preparing for the 2027 national college entrance examination (gaokao).
Development may therefore slow down, or stall for a while; please bear with it.

## License

MIT — see [LICENSE](LICENSE). llama.cpp is also MIT and may be used and redistributed freely.

The full Chinese documentation (models, voice input, web search, API details) is in the [main README](../README.md).
