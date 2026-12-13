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

Faites tourner des modèles GGUF hors ligne sur votre appareil Android : discussion dans l'app, API LAN compatible OpenAI et discussion web dans le navigateur. L'inférence se fait entièrement localement, rien n'est envoyé.

- Moteur : [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT), relié via JNI — pas de Python, pas de Termux.
- Interface : Kotlin + Jetpack Compose + Material 3, adaptée aux tablettes (double colonne / barre latérale).
- Testé sur une Xiaomi Pad 7 (8 Go / arm64 / HyperOS 4) ; compatible Android 10+ arm64.

## Captures

| Discussion | Modèles | API LAN |
| --- | --- | --- |
| ![Discussion](../docs/screenshots/chat.png) | ![Modèles](../docs/screenshots/models.png) | ![API](../docs/screenshots/api.png) |

## Fonctionnalités

| Fonction | Description |
| --- | --- |
| Inférence locale | llama.cpp compilé statiquement dans l'APK, accélération armv8.2 dotprod/fp16 et alignement sur pages 16 Ko. |
| Gestion des modèles | Téléchargement en un geste de 7 modèles recommandés (reprise possible), import GGUF local, téléchargement par lien direct, recherche HuggingFace. |
| Changement de modèle | Plusieurs modèles conservés et commutables à volonté ; le dernier modèle est mémorisé et chargé automatiquement. |
| Discussion | Sortie en flux, rendu Markdown (blocs de code copiables), arrêt / régénération, sessions persistantes ; chaque réponse affiche icône, nom, tok/s moyen et tok/s en direct. |
| API LAN | Compatible OpenAI : `/v1/chat/completions` (flux SSE), `/v1/completions`, `/v1/models`, `/health`. |
| Recherche web | Optionnelle : Bing (sans clé, accessible depuis la Chine) ou SearXNG auto-hébergé ; les extraits servent de référence au modèle, les sources sont citées. Fonctionne aussi avec `web_search: true`. |
| Discussion web | `http://<IP locale>:8080/` ouvre la page de discussion (page unique intégrée, sans CDN) ; `/docs` décrit l'API. |
| Contrôle d'accès | Jeton Bearer optionnel, port configurable ; service au premier plan maintenu en écran verrouillé. |
| Saisie vocale | Désactivée par défaut (la bibliothèque vocale n'est même pas chargée). Maintenez le micro pour parler, relâchez pour écrire ; reconnaissance système (en ligne) d'abord, repli sur whisper.cpp hors ligne. Détection automatique de la langue ; le mélange chinois–anglais n'est pas forcé en chinois. |
| Interface | Suivi système / clair / sombre ; navigation basse sur téléphone, barre latérale sur tablette, liste de sessions permanente sur très large écran. |

## Démarrage rapide

1. Téléchargez la dernière APK depuis [Releases](https://github.com/Emrys-pp/Mikan-LLM/releases/latest) et installez-la (autorisez les sources inconnues).
2. Ouvrez l'app → **Modèles** → choisissez un modèle recommandé et téléchargez-le (un 3B Q4 fait ~2 Go, compatible sur la plupart des appareils).
3. Il se charge automatiquement après le téléchargement ; discutez dans **Discussion**.
4. Pour un autre appareil : **API** → démarrez le service ; la page montre `http://<IP LAN>:8080/v1` et un QR code.

## Compiler depuis les sources

> **Récupérez d'abord les dépendances.** `llama.cpp` n'est pas dans le dépôt, sinon la configuration échoue avec
> `add_subdirectory given source ... /llama.cpp which is not an existing directory`.

Lancez une fois `./scripts/fetch-deps.sh` à la racine (Git Bash / WSL / macOS / Linux).

```bash
# Nécessite : JDK 17, Android SDK 36, NDK 27.2.12479018, CMake 3.22.1
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./scripts/fetch-deps.sh        # récupère llama.cpp / whisper.cpp (~170 Mo, non committé)
./gradlew :app:assembleRelease
# Sortie : app/build/outputs/apk/release/app-release-unsigned.apk
```

> **Note Android Studio.** Si vous ouvrez le projet dans l'IDE, réglez **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** sur JDK 17 (ou 21) ; n'utilisez pas JDK 25. Gradle 8.14.x prend en charge jusqu'à JDK 24 ; avec JDK 25, l'erreur `Incompatible Gradle JVM version` apparaît.

La première compilation assemble aussi llama.cpp, environ 8–12 minutes sur une machine à 4 cœurs ; les compilations Kotlin incrémentales suivantes durent 1–2 minutes.

## Note sur la maintenance

L'auteur prépare l'examen d'entrée à l'université (gaokao) de 2027. Le développement peut donc ralentir ou s'interrompre un temps.

## Licence

MIT — voir [LICENSE](LICENSE). llama.cpp est aussi MIT, libre d'usage et de redistribution.

La documentation complète (modèles, saisie vocale, recherche web, détails API) est dans le [README principal](../README.md) (chinois).
