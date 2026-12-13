<p align="center">
  <img src="docs/screenshots/icon.png" width="132" alt="Mikan">
</p>

<h1 align="center">Mikan</h1>

<p align="center">
  <a href="https://github.com/Emrys-pp/Mikan-LLM/releases/latest"><img src="https://img.shields.io/github/v/release/Emrys-pp/Mikan-LLM?label=release" alt="Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="License"></a>
  <img src="https://img.shields.io/badge/Android-10%2B%20arm64-3ddc84" alt="Platform">
</p>

<p align="center">
  <a href="./README.md">简体中文</a> ·
  <a href="./docs/README.zh-Hant.md">繁體中文</a> ·
  <a href="./docs/README.en.md">English</a> ·
  <a href="./docs/README.ja.md">日本語</a> ·
  <a href="./docs/README.de.md">Deutsch</a> ·
  <a href="./docs/README.fr.md">Français</a> ·
  <a href="./docs/README.es.md">Español</a> ·
  <a href="./docs/README.ru.md">Русский</a>
</p>

在 Android 设备上离线跑 GGUF 大模型：应用内对话 + 局域网 OpenAI 兼容 API + 浏览器网页对话。
推理全部在设备本地完成，不联网、不上传任何内容。

> **维护说明**：作者正在备战 2027 年高考，项目更新可能会变慢，甚至阶段性停滞，敬请谅解。

- 引擎：[llama.cpp](https://github.com/ggml-org/llama.cpp)（MIT），JNI 直连，无 Python、无 Termux
- 界面：Kotlin + Jetpack Compose + Material 3，针对平板做了双栏 / 侧边导航适配
- 测试设备：小米平板 7（8GB / arm64 / HyperOS 4），同时兼容 Android 10+ 的 arm64 设备

## 截图

| 对话 | 模型 | 局域网接口 |
| --- | --- | --- |
| ![对话](docs/screenshots/chat.png) | ![模型](docs/screenshots/models.png) | ![局域网接口](docs/screenshots/api.png) |

## 功能

| 能力 | 说明 |
| --- | --- |
| 本地推理 | llama.cpp 静态编译进 APK，含 armv8.2 dotprod/fp16 加速与 16KB 页对齐 |
| 模型管理 | 内置 7 个推荐模型一键下载（断点续传）、本地 GGUF 导入、URL 直链下载、HuggingFace 在线搜索 |
| 多模型切换 | 可同时存放多个模型，随时切换；记住上次使用的模型并自动加载 |
| 对话 | 流式输出、Markdown 渲染（代码块可复制）、停止生成、重新生成、会话持久化；每条回答显示模型图标（按名称自动匹配）、模型名、平均 tok/s 与生成中的实时 tok/s |
| 局域网 API | OpenAI 兼容：`/v1/chat/completions`（含 SSE 流式）、`/v1/completions`、`/v1/models`、`/health` |
| 联网搜索 | 可选：先抓 Bing（无需密钥，国内可达）或自建 SearXNG 的结果，把摘要作为参考资料喂给模型，回答下附来源；API 传 `web_search: true` 同样生效 |
| 网页对话 | `http://<本地IP>:8080/` 直接打开就是聊天界面（内嵌单页，不联网、不引 CDN），`/docs` 为接口说明 |
| 访问控制 | 可选 Bearer Token；端口可改；前台服务常驻，锁屏不掉线 |
| 参数 | 上下文长度、线程数、温度、top-p、top-k、重复惩罚、最大输出、系统提示词、回答风格（简洁/标准/详细） |
| 语音输入 | 设置里总开关（默认关，关掉连语音库都不加载）。开启后按住麦克风说话、松手出字、上滑取消；系统识别（联网）优先，断网自动切本地 whisper.cpp。语言自动检测，中英混说不硬转中文 |
| 界面 | 跟随系统 / 浅色 / 深色；手机底部导航，平板侧边导航，超宽屏常驻会话列表 |
| 多语言 | 跟随系统 / 简体中文 / 繁體中文（臺灣 · 香港 · 澳門）/ English / 日本語 / Deutsch / Français / Español / Русский，设置页可切换 |
| GPU 加速 | 适配中。目前推理全部跑在 CPU 上（armv8.2 dotprod + fp16）；Vulkan 后端在 8GB 设备上实测会把模型权重挤进换页区，反而变慢，所以暂时没有打开。后续会针对大内存设备单独做 GPU 路径，并在设置里提供开关。 |

## 快速开始

### 直接安装

1. 到 [Releases](https://github.com/Emrys-pp/Mikan-LLM/releases/latest) 下载最新的 `Mikan-v1.1.0.apk` 安装（需要允许安装未知来源应用）。
2. 打开应用 → **模型** → 选一个推荐模型点「下载」（3B Q4 约 2GB，多数机型都跑得动）。
3. 下载完成会自动加载，回到 **对话** 直接聊。
4. 需要给别的应用调用：**接口** → 启动服务，页面会显示 `http://<内网IP>:8080/v1` 和二维码。

### 从源码构建

> **先拉依赖。** `llama.cpp` 没有随仓库分发，直接编译会在 CMake 配置阶段报
> `add_subdirectory given source ... /llama.cpp which is not an existing directory`。
> 在项目根目录跑一次 `./scripts/fetch-deps.sh`（Git Bash / WSL / macOS / Linux 都可以），
> 手头没有 bash 的话用下面 Windows 那条命令。

```bash
# 需要 JDK 17、Android SDK 36、NDK 27.2.12479018、CMake 3.22.1
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

./scripts/fetch-deps.sh        # 拉取 llama.cpp / whisper.cpp（约 170MB，不进仓库）
./gradlew :app:assembleRelease
# 产物：app/build/outputs/apk/release/app-release-unsigned.apk
```

> **Android Studio 注意。** 用 IDE 打开时，在 **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** 选择 JDK 17（或 21）；不要用 JDK 25。Gradle 8.14.x 最高支持到 JDK 24，选 JDK 25 会报 `Incompatible Gradle JVM version`。

首次编译会连同 llama.cpp 一起编译，约 8-12 分钟（4 核机器）；之后的 Kotlin 增量编译约 1-2 分钟。

Windows 上不想装 Git Bash，直接在 PowerShell 里跑这几行效果一样：

```powershell
git clone --filter=blob:none --no-checkout https://github.com/ggml-org/llama.cpp.git app/src/main/cpp/llama.cpp
git -C app/src/main/cpp/llama.cpp checkout 9fa7a33c
```

`whisper.cpp` 只在重新编译语音库时才需要，日常构建用仓库里预编译好的 `libvoice.so`，可以不拉。


签名：

```bash
apksigner sign --ks your.jks --ks-key-alias youralias \
  --out Mikan.apk app/build/outputs/apk/release/app-release-unsigned.apk
```

> `local.properties` 里写 `sdk.dir=...` 也可以，不必用环境变量。

## 模型

只支持 **单文件 `.gguf`**（分片模型如 `*-00001-of-00002` 暂不支持，在线搜索时已自动过滤）。

内置推荐（走 hf-mirror.com 国内镜像，速度较快）：

| 模型 | 量化 | 体积 | 适用 |
| --- | --- | --- | --- |
| Qwen2.5 1.5B Instruct | Q4_K_M | 1.04 GB | 最快，随手问答 |
| DeepSeek-R1-Distill 1.5B | Q4_K_M | 1.04 GB | 轻量，但会先写推理过程 |
| Qwen2.5 3B Instruct | Q4_K_M | 1.96 GB | 速度与质量最均衡 |
| Qwen3 4B | Q4_K_M | 2.33 GB | 推理更强，稍慢 |
| Qwen2.5 7B Instruct | Q3_K_M | 3.55 GB | 上限档，偏慢 |
| DeepSeek-R1-Distill 7B | Q3_K_M | 3.55 GB | 带思维链的上限档 |
| MiniCPM4.1 8B | Q4_K_M | 4.63 GB | 非 Qwen 底座，内存吃紧时极易被杀 |

> 为什么 Qwen 占一半：手机上跑得顺的是 1.5B–4B 档，这一档中文生态最全的是 Qwen。
> DeepSeek 自研的是 671B MoE，移动端放不下；手机上的 `DeepSeek-R1-Distill` 是把 R1 蒸馏进
> Qwen2.5/Llama 小底座，文件大小与 Qwen 几乎相同，本质仍是 Qwen 骨架。

三种导入方式：

1. **内置列表** —— 点下载，支持断点续传，可取消。
2. **导入文件** —— 从文件管理器选任意 `.gguf`（社区的各种微调、合并、abliterated 版本都可以）。
3. **在线搜索** —— 输入关键词搜 HuggingFace 仓库，点进去选文件下载；可切换官方站 / 国内镜像。

> 关于「无审查模型」：这不是软件功能，而是模型权重本身的属性。本应用不内置任何特定取向的权重，
> 但支持导入任意 GGUF，因此想用哪一版由你决定。请自行遵守所在地法律法规。

## 语音输入

设置 → 语音输入 → 「启用语音输入」打开后，输入框左边出现麦克风：

- **按住**说话，提示条显示「松手结束 · 上滑取消」
- **松手**出字：默认填进输入框自己改，开「松手直接发送」则直接发出
- **按住时往上滑**超过 56dp 再松手 = 取消，什么都不留

引擎三档：自动（有网走系统 `SpeechRecognizer`，断网/系统报网络错误时切本地）、系统、离线。
离线模型 whisper-base 57MB / whisper-small 181MB，走 hf-mirror 断点续传。

两个经验参数：语言传空字符串 = 自动检测（早期写死 `zh` 会把 apple 这类英文词按中文音素硬转）；
单次录音上限 30 秒，防止手指卡住录出一分钟音频。识别完成后提示行会显示
`加载 Xms · 转写 Xms · 音频 Xs`，慢在哪一目了然。

## 联网搜索

本地小模型本身没有联网能力，搜索是应用代做的：抓搜索页 → 提取标题/摘要 → 塞进 system prompt 当参考资料 → 模型照资料回答并标编号。

- 引擎：Bing（`cn.bing.com`，无密钥）或自建 SearXNG（需开启 JSON 输出），失败自动换另一个重试
- 开关：对话页输入框上方的「联网」，或请求体 `"web_search": true`
- 追问识别：≤14 字且只含「详细/继续/举个例子」等提示词时视为追问，不触发搜索、沿用上一条来源，并提示模型展开说明
- 深度检索（`deep_search`）：模型先改写关键词 → 判定摘要是否够用、不够则换词补搜一轮 → 抓前两条网页正文；默认关，3B 约多花 3–8 秒
- 正文提取：默认本地解析——去掉导航/脚本/页脚，优先 `<article>`/`<main>`，只留长度 ≥24 的段落；也可在设置里切到 Jina Reader（`r.jina.ai`，会渲染页面，JS 站点更准，代价是多一次网络往返）
- 搜索轮数上限：设置里可调 1–4 轮，默认 2。搜满上限仍为空就停止联网，改成「未检索到资料」+ 本地知识作答，气泡里会标注一句，不再无限重试
- 响应：`sources` 数组（标题/URL/摘要），客户端忽略也不影响兼容
- 网页版右上角可直接切换本机已安装的模型（`GET /v1/models` 列全部模型并标 `loaded`，`POST /v1/models/load {"id": "..."}` 阻塞到权重装载完成）
- 已知边界：默认只读前两条正文各约 1100 字；引用编号在 1.5B–3B 上不一定严谨，需人工核对

## 模型页与切换

- 模型页顶部是「已安装模型」：点任意一行即切换（正在用的那一行有「使用中」和「卸载」），删除在行尾
- 下方的「推荐模型」只留下载入口：名称、参数、体积一行，右侧圆形按钮下载，下载中显示百分比
- 已装过的推荐模型不再出现在推荐列表里，避免同一个模型两处出现

## 对话与记录

- 启动行为：默认每次打开都新建一条空对话，旧对话仍在历史里；关掉「启动时新建对话」就恢复成上次那条
- 气泡头部（模型名 · 平均 tok/s · 总 tok）随对话一起存进 `conversations/<id>.json`，重进、切换对话、覆盖升级都不会丢
- 老版本存下的消息没有模型名，加载时用同一会话里较新消息的名字回填，不会再单独冒出一个「本地模型」

## 回答风格

小模型（1.5B–3B）对提示词里的「简洁」几乎是字面执行，旧版默认提示词写着「回答简洁、准确、有条理」，
结果就是永远只回一句话。处理方式：

- 默认提示词改成「先给结论，再展开必要的说明」，并要求不要只回一句；老配置命中旧值时自动迁移
- 新增 `answerStyle`：0 简洁 / 1 标准 / 2 详细，切换时同步把 `maxTokens` 设为 512 / 1024 / 2048
- 风格后缀追加在系统提示词之后，用户自己改过的提示词不会被覆盖

提示词能解决「说不说」，但解决不了「说不完」——那部分要靠 `maxTokens`，两者一起调才有用。

## 局域网 API

启动后任意支持 OpenAI 协议的客户端都能用，`api_key` 未设置口令时随便填。

```bash
curl http://192.168.1.10:8080/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"messages":[{"role":"user","content":"你好"}]}'
```

```python
from openai import OpenAI

client = OpenAI(base_url="http://192.168.1.10:8080/v1", api_key="none")
print(client.chat.completions.create(
    model="local",
    messages=[{"role": "user", "content": "你好"}],
).choices[0].message.content)
```

流式只要加 `"stream": true`。设了口令时请求头带 `Authorization: Bearer <口令>`。

同一时刻只处理一个请求，多个客户端会排队 —— 这是单模型的物理限制，不是 bug。

## 项目结构

```
app/src/main/
├── cpp/
│   ├── CMakeLists.txt      armv8.2-a+dotprod+fp16、16KB 页对齐
│   ├── llama.cpp/          vendored 上游源码（见下方说明）
│   ├── whisper.cpp/        vendored 语音识别源码（裁剪掉非 arm64 后端）
│   ├── whisper_build/      独立 CMake 工程：whisper.cpp → libvoice.so
│   ├── adb_pairing.cpp     无线调试配对（移植自 Shizuku 的原生实现）
│   └── native_llm.cpp      JNI 引擎：加载、KV 前缀复用、逐 token 解码
├── jniLibs/arm64-v8a/      libvoice.so（预编译，scripts/build-voice-android.sh 产出）
├── java/com/emrys/mikan/
│   ├── App.kt              进程级单例，持有 AppController
│   ├── core/               LlmEngine（串行化推理）、NativeEngine（JNI 声明）
│   ├── data/               Prefs、ModelCatalog、ModelStore、ConversationStore、WebSearch
│   ├── server/             ApiServer（Ktor + CIO）、ApiService（前台服务）
│   └── ui/                 AppController、AppRoot、Chat/Models/Api/Settings、Markdown
└── res/                    20 个自绘线描图标 + 主题 + FileProvider 配置
```

### 关于第三方依赖

`llama.cpp` 和 `whisper.cpp` 没有放进仓库——两者合计约 170MB，且全是上游源码，跟着 App 的提交走没有意义。
克隆后执行一次：

```bash
./scripts/fetch-deps.sh
```

脚本会把两个仓库取到 `app/src/main/cpp/` 下。默认就锁定在本项目测试过的版本：
llama.cpp 提交 `9fa7a33c`（2026-11-26 的 main，自报 1.1.0-dev）、whisper.cpp `v1.9.6`。
上游改动频繁，不建议随便跟 master；确实想换版本就传环境变量：

```bash
LLAMA_REF=b7010 WHISPER_REF=v1.7.5 ./scripts/fetch-deps.sh
```

CMake 里的 `add_subdirectory` 路径不用改；如果上游改了 API，编译会在 `native_llm.cpp` 报错，按提示对齐即可。

语音模型是预编译的：`app/src/main/jniLibs/arm64-v8a/libvoice.so` 已随仓库提供。
需要重新生成时跑 `./scripts/build-voice-android.sh`（路径里的 NDK 版本按本机实际情况改）。

## 更新记录

### 1.1.0

- 多语言界面：跟随系统 / 简体中文 / 繁體中文（臺灣 · 香港 · 澳門）/ English / 日本語 / Deutsch / Français / Español / Русский，在设置页即可切换。
- 关于页署名 `by Emrys`；功能介绍页直接展示仓库 README（优先在线拉取，离线或超时回退本地副本）。
- 返回键导航：子页面 / 弹窗返回先逐级回退，主页面双击返回才退出应用。
- README 提供多语言切换。

### 1.0.1

修复加载模型闪退。

### 1.0.0

首个公开版本。

- 本地推理：llama.cpp 静态编入 APK，GGUF 模型全程离线运行。
- 模型管理：推荐模型一键下载、本地导入、直链下载、HuggingFace 搜索，多模型随时切换。
- 对话：流式输出、Markdown、代码块复制、思考过程折叠、多会话历史、语音输入（系统识别 + 本地 whisper 兜底）。
- 深度思考与联网搜索：多步拆解、Bing / SearXNG 检索、正文提取，可选 Jina Reader。
- 局域网接口：OpenAI 兼容 API（`/v1/chat/completions`、`/v1/completions`、`/v1/models`、`/v1/models/load`），可选 Bearer 口令，前台服务常驻。
- 网页端：同一 Wi-Fi 下浏览器直接聊天，DeepSeek 风格布局，内嵌单页不依赖任何 CDN。
- 极限模式：生成前停掉其他应用把内存让给模型，通过应用自带的无线调试通道授权（通知栏直接输配对码，启动自动重连）。
- 平板与手机自适应：侧边导航 / 底部导航、跟随系统或手选浅深色、可选禁止截屏。

## 已知限制

- 只编译 `arm64-v8a`，不支持 32 位设备和 x86 模拟器。
- 7B 以上模型在内存小于 8GB 的设备上容易被系统杀掉，建议 ≤4B Q4。
- 上下文 16K 时 KV cache 占用明显，内存紧张的设备建议 4K-8K。
- API 目前是单并发、无队列超时控制；作为个人工具够用，不适合当生产服务。
- GPU 加速尚未提供（适配中，见上表）。
- 语音：系统识别在部分国产 ROM 上会返回 `ERROR_CLIENT(5)`（语音服务尚未绑定时调 startListening），
  已加一次 350ms 后的重试；仍失败会在「自动」模式下落到本地 whisper。
- 语音：离线转写速度与音频长度线性相关，一句 3 秒的话约 1–2 秒出字，别指望实时。

## 协议

MIT，见 [LICENSE](LICENSE)。llama.cpp 亦为 MIT，可自由商用与再分发。
