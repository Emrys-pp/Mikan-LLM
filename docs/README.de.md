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

GGUF-Sprachmodelle laufen offline auf deinem Android-Gerät: Chat in der App, OpenAI-kompatible LAN-API und Web-Chat im Browser. Die Inferenz läuft vollständig lokal auf dem Gerät, es wird nichts hochgeladen.

- Engine: [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT), angebunden über JNI — kein Python, kein Termux nötig.
- Oberfläche: Kotlin + Jetpack Compose + Material 3, an Tablet-Layout (zweispaltig / Seitenleiste) angepasst.
- Getestet auf einem Xiaomi Pad 7 (8 GB / arm64 / HyperOS 4); kompatibel mit Android 10+ arm64-Geräten.

## Screenshots

| Chat | Modelle | LAN-API |
| --- | --- | --- |
| ![Chat](../docs/screenshots/chat.png) | ![Modelle](../docs/screenshots/models.png) | ![API](../docs/screenshots/api.png) |

## Funktionen

| Funktion | Beschreibung |
| --- | --- |
| Lokale Inferenz | llama.cpp statisch in die APK kompiliert, mit armv8.2 dotprod/fp16-Beschleunigung und 16 KB-Seitenausrichtung. |
| Modellverwaltung | Ein-Tipp-Download von 7 Empfehlungsmodellen (fortsetzbar), lokaler GGUF-Import, Direktlink-Download, HuggingFace-Suche. |
| Modellwechsel | Mehrere Modelle vorhalten und jederzeit wechseln; das letzte Modell wird gemerkt und automatisch geladen. |
| Chat | Streaming-Ausgabe, Markdown-Darstellung (kopierbare Codeblöcke), Stoppen/Regenerieren, dauerhafte Sitzungen; jede Antwort zeigt Modell-Icon, Name, Ø tok/s und aktuelle tok/s. |
| LAN-API | OpenAI-kompatibel: `/v1/chat/completions` (SSE-Streaming), `/v1/completions`, `/v1/models`, `/health`. |
| Websuche | Optional: Bing (kein Schlüssel, in China erreichbar) oder selbst gehostetes SearXNG; Treffer werden als Referenz an das Modell gegeben, Quellen werden in der Antwort genannt. Auch per `web_search: true` im API-Aufruf. |
| Web-Chat | Unter `http://<lokale IP>:8080/` öffnet sich die Chat-Seite (eingebettete Einzelseite, kein CDN); `/docs` ist die API-Beschreibung. |
| Zugriffskontrolle | Optionales Bearer-Token, anpassbarer Port; Vordergrunddienst hält die Sitzung im Sperrbildschirm aufrecht. |
| Spracheingabe | Standardmäßig aus (die Sprachbibliothek wird dann nicht einmal geladen). Mikrofon halten zum Sprechen, Loslassen zum Ausgabe; Systemerkennung (online) zuerst, offline fällt es auf lokales whisper.cpp zurück. Sprache wird automatisch erkannt, gemischtes Chinesisch–Englisch wird nicht zwanghaft zu Chinesisch. |
| Oberfläche | System / hell / dunkel; unten Navigation am Handy, Seitenleiste am Tablet, permanente Sitzungsliste auf sehr breiten Bildschirmen. |

## Schnellstart

1. Neueste APK von [Releases](https://github.com/Emrys-pp/Mikan-LLM/releases/latest) herunterladen und installieren (Installation aus unbekannten Quellen erlauben).
2. App öffnen → **Modelle** → Empfehlungsmodell wählen und herunterladen (3B Q4 ca. 2 GB, läuft auf den meisten Geräten).
3. Wird nach dem Download automatisch geladen; im **Chat** geht es los.
4. Aufruf aus einer anderen App: **API** → Dienst starten. Die Seite zeigt `http://<LAN-IP>:8080/v1` und einen QR-Code.

## Build aus dem Quellcode

> **Zuerst Abhängigkeiten holen.** `llama.cpp` liegt nicht im Repository; sonst scheitert die Konfiguration mit
> `add_subdirectory given source ... /llama.cpp which is not an existing directory`.

Einmalig `./scripts/fetch-deps.sh` im Projektstamm ausführen (Git Bash / WSL / macOS / Linux).

```bash
# Benötigt: JDK 17, Android SDK 36, NDK 27.2.12479018, CMake 3.22.1
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./scripts/fetch-deps.sh        # llama.cpp / whisper.cpp holen (~170 MB, nicht committen)
./gradlew :app:assembleRelease
# Ausgabe: app/build/outputs/apk/release/app-release-unsigned.apk
```

> **Hinweis zu Android Studio.** Öffnen Sie das Projekt in der IDE, stellen Sie unter **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** JDK 17 (oder 21) ein; JDK 25 nicht verwenden. Gradle 8.14.x unterstützt maximal JDK 24 — bei JDK 25 erscheint `Incompatible Gradle JVM version`.

Der erste Build kompiliert llama.cpp mit, ca. 8–12 Minuten auf einem 4-Kern-Rechner; spätere inkrementelle Kotlin-Builds dauern 1–2 Minuten.

## Hinweis zur Wartung

Der Autor bereitet sich auf die Hochschulaufnahme (Gaokao) 2027 vor. Die Entwicklung kann daher langsamer werden oder zeitweise pausieren.

## Lizenz

MIT — siehe [LICENSE](LICENSE). llama.cpp ist ebenfalls MIT und darf frei genutzt und weiterverteilt werden.

Die vollständige Dokumentation (Modelle, Spracheingabe, Websuche, API-Details) liegt im [Haupt-README](../README.md) (Chinesisch).
