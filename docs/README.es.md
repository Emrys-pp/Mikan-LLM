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

Ejecuta modelos GGUF sin conexión en tu dispositivo Android: chat en la app, API de LAN compatible con OpenAI y chat web en el navegador. La inferencia se realiza por completo en el dispositivo; no se sube nada.

- Motor: [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT), conectado mediante JNI — sin Python ni Termux.
- Interfaz: Kotlin + Jetpack Compose + Material 3, adaptada para tabletas (doble columna / barra lateral).
- Probado en una Xiaomi Pad 7 (8 GB / arm64 / HyperOS 4); compatible con Android 10+ arm64.

## Capturas

| Chat | Modelos | API LAN |
| --- | --- | --- |
| ![Chat](../docs/screenshots/chat.png) | ![Modelos](../docs/screenshots/models.png) | ![API](../docs/screenshots/api.png) |

## Funciones

| Función | Descripción |
| --- | --- |
| Inferencia local | llama.cpp compilado estáticamente en el APK, con aceleración armv8.2 dotprod/fp16 y alineación a páginas de 16 KB. |
| Gestión de modelos | Descarga con un toque de 7 modelos recomendados (reanudable), importación local de GGUF, descarga por enlace directo, búsqueda en HuggingFace. |
| Cambio de modelo | Varios modelos guardados y conmutables en cualquier momento; recuerda el último modelo y lo carga automáticamente. |
| Chat | Salida en streaming, renderizado Markdown (bloques de código copiables), detener / regenerar, sesiones persistentes; cada respuesta muestra icono, nombre, tok/s medio y tok/s en vivo. |
| API LAN | Compatible con OpenAI: `/v1/chat/completions` (stream SSE), `/v1/completions`, `/v1/models`, `/health`. |
| Búsqueda web | Opcional: Bing (sin clave, accesible desde China) o SearXNG autohospedado; los fragmentos sirven de referencia al modelo y se citan las fuentes. También con `web_search: true`. |
| Chat web | En `http://<IP local>:8080/` se abre la página de chat (página única integrada, sin CDN); `/docs` describe la API. |
| Control de acceso | Token Bearer opcional, puerto configurable; servicio en primer plano que mantiene la sesión en la pantalla de bloqueo. |
| Entrada de voz | Desactivada por defecto (la biblioteca de voz ni siquiera se carga). Mantén el micrófono para hablar, suelta para escribir; primero reconocimiento del sistema (en línea), con respaldo local de whisper.cpp sin conexión. Detección automática de idioma; el chino–inglés mezclado no se fuerza a chino. |
| Interfaz | Según sistema / claro / oscuro; navegación inferior en móvil, barra lateral en tableta, lista de sesiones permanente en pantallas muy anchas. |

## Inicio rápido

1. Descarga la última APK desde [Releases](https://github.com/Emrys-pp/Mikan-LLM/releases/latest) e instálala (permite orígenes desconocidos).
2. Abre la app → **Modelos** → elige un modelo recomendado y descárgalo (un 3B Q4 ocupa ~2 GB, funciona en la mayoría de dispositivos).
3. Se carga automáticamente al terminar; empieza a chatear en **Chat**.
4. Para usarla desde otra app: **API** → inicia el servicio; la página muestra `http://<IP LAN>:8080/v1` y un código QR.

## Compilar desde el código fuente

> **Primero obtén las dependencias.** `llama.cpp` no va en el repositorio; si no, la configuración falla con
> `add_subdirectory given source ... /llama.cpp which is not an existing directory`.

Ejecuta una vez `./scripts/fetch-deps.sh` en la raíz del proyecto (Git Bash / WSL / macOS / Linux).

```bash
# Requiere: JDK 17, Android SDK 36, NDK 27.2.12479018, CMake 3.22.1
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./scripts/fetch-deps.sh        # obtiene llama.cpp / whisper.cpp (~170 MB, sin commit)
./gradlew :app:assembleRelease
# Salida: app/build/outputs/apk/release/app-release-unsigned.apk
```

> **Nota de Android Studio.** Si abres el proyecto en el IDE, establece **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** en JDK 17 (o 21); no uses JDK 25. Gradle 8.14.x admite hasta JDK 24; con JDK 25 sale `Incompatible Gradle JVM version`.

La primera compilación también compila llama.cpp, unos 8–12 minutos en una máquina de 4 núcleos; las compilaciones incrementales de Kotlin tardan 1–2 minutos.

## Nota de mantenimiento

El autor se prepara para el examen de ingreso a la universidad (gaokao) de 2027. El desarrollo puede por eso ralentizarse o detenerse un tiempo.

## Licencia

MIT — ver [LICENSE](LICENSE). llama.cpp también es MIT y puede usarse y redistribuirse libremente.

La documentación completa (modelos, entrada de voz, búsqueda web, detalles de la API) está en el [README principal](../README.md) (chino).
