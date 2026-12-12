package com.emrys.mikan.ui

import com.emrys.mikan.Str

import com.emrys.mikan.R

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import java.util.Locale
import androidx.compose.runtime.setValue
import com.emrys.mikan.core.ChatMessage
import com.emrys.mikan.core.GenParams
import com.emrys.mikan.core.AudioCapture
import com.emrys.mikan.core.LlmEngine
import com.emrys.mikan.core.VoiceEngine
import com.emrys.mikan.data.Conversation
import com.emrys.mikan.data.DocAttachment
import com.emrys.mikan.data.DocText
import com.emrys.mikan.data.DocWord
import com.emrys.mikan.data.ConversationStore
import com.emrys.mikan.data.CustomModel
import com.emrys.mikan.data.HfFile
import com.emrys.mikan.data.HfRepo
import com.emrys.mikan.data.InstalledModel
import com.emrys.mikan.data.Lang
import com.emrys.mikan.data.ModelCatalog
import com.emrys.mikan.data.ModelSpec
import com.emrys.mikan.data.ModelStore
import com.emrys.mikan.data.Prefs
import com.emrys.mikan.data.StoredMessage
import com.emrys.mikan.server.ApiService
import com.emrys.mikan.core.DeepSearch
import com.emrys.mikan.core.DeepThink
import com.emrys.mikan.core.ExtremeMode
import com.emrys.mikan.core.ShellBridge
import com.emrys.mikan.core.ThinkSplitter
import com.emrys.mikan.core.stripThink
import com.emrys.mikan.data.SearchHit
import com.emrys.mikan.data.VoiceStore
import com.emrys.mikan.data.WebSearch
import com.emrys.mikan.server.ApiState
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.pow

/** One rendered chat bubble. Content is observable so streaming only recomposes that item. */
/** One row of the "big task" plan shown above the answer. 0 waiting, 1 running, 2 done. */
class PlanStep(val title: String) {
    var status by mutableStateOf(0)
}

class ChatMsg(val role: String, initial: String) {
    var content by mutableStateOf(initial)
    var streaming by mutableStateOf(false)
    var failed by mutableStateOf(false)

    /** Name of the model that produced this reply, captured when generation starts. */
    var modelName by mutableStateOf("")

    /** Tokens received so far, and the final average speed / wall time once done. */
    var tokens by mutableStateOf(0)
    var avgSpeed by mutableStateOf(0f)
    var seconds by mutableStateOf(0f)

    /** Sampled from the engine while streaming; drives the live counter. */
    var liveSpeed by mutableStateOf(0f)

    /** Web pages this reply was grounded on (empty when search was off or returned nothing). */
    var sources by mutableStateOf<List<SearchHit>>(emptyList())
    var searching by mutableStateOf(false)

    /** Search ran but came back empty after all rounds; the answer is local knowledge only. */
    var noResults by mutableStateOf(false)

    /** Human readable progress while the search pipeline runs, shown in the bubble header. */
    var stage by mutableStateOf("")

    /** Files the user attached to this message, shown as chips in the bubble. */
    var files by mutableStateOf<List<String>>(emptyList())

    /** Reasoning stream of a thinking model, shown above the answer like DeepSeek does. */
    var reasoning by mutableStateOf("")
    var thinking by mutableStateOf(false)
    var thinkSeconds by mutableStateOf(0)
    var thinkOpen by mutableStateOf(true)

    /** Plan of a deep-think answer: the parts and how far each one got. */
    val steps = mutableStateListOf<PlanStep>()
    var planTitle by mutableStateOf("")
    var planOpen by mutableStateOf(true)
    var planSeconds by mutableStateOf(0)
}

data class DlProgress(val done: Long, val total: Long) {
    val fraction: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/**
 * Application-scoped UI state. Lives in [com.emrys.mikan.App] so that rotation,
 * split-screen resizes and backgrounding never interrupt a generation.
 */
private const val OVERHEAD_MB = 700

/** KV per token (KB) assumed for a model that has never been loaded on this device. */
private const val KV_KB_PER_BILLION = 19f

private val WORD_INTENT = Regex(
    "单词|生词|词汇|词频|释义|什么意思|翻译|translate|meaning|vocabulary|word",
    RegexOption.IGNORE_CASE
)

/**
 * The model the next load would put in memory. Built from the engine while a model is loaded
 * (`measured = true`), otherwise from the gguf file that would be loaded next. The settings
 * preview is a pure function of this and the slider values, so it never depends on load state.
 */
data class ModelProfile(
    val name: String,
    val weightsMb: Float,
    val paramsB: Float,
    val kvKbPerToken: Float,
    val measured: Boolean
)

class AppController(private val app: Context) {

    val prefs = Prefs(app)
    val store = ModelStore(app, prefs)
    private val convStore = ConversationStore(app)
    val voiceStore = VoiceStore(app)

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "llm-io").apply { isDaemon = true } }
    private val net = Executors.newSingleThreadExecutor { r -> Thread(r, "llm-net").apply { isDaemon = true } }

    /** Extreme mode bookkeeping: packages disabled in this run get re-enabled when it ends. */
    private var disabledThisRun: Set<String> = emptySet()
    var extremeStatus by mutableStateOf("")
        private set

    // ------------------------------------------------------------ observable

    var tab by mutableStateOf(0)

    /** Set by the stop button so the big-task loop can quit between steps. */
    @Volatile private var bigTaskCancelled = false

    /** Documents attached to the composer. They stay put across turns until removed. */
    var attachments by mutableStateOf<List<DocAttachment>>(emptyList())
        private set
    var attaching by mutableStateOf(false)
        private set

    // ---------------------------------------------------- observable settings

    var themeMode by mutableStateOf(prefs.themeMode)
    var lang by mutableStateOf(Lang.current(app))
        private set
    var hfSource by mutableStateOf(prefs.hfSource)
        private set
    var hfBase by mutableStateOf(store.hfBase)
        private set
    var mirrorBusy by mutableStateOf(false)
        private set
    var contextSize by mutableStateOf(prefs.contextSize)
        private set
    var threads by mutableStateOf(prefs.threads)
        private set
    var temperature by mutableStateOf(prefs.temperature)
        private set
    var topP by mutableStateOf(prefs.topP)
        private set
    var topK by mutableStateOf(prefs.topK)
        private set
    var repeatPenalty by mutableStateOf(prefs.repeatPenalty)
        private set
    var maxTokens by mutableStateOf(prefs.maxTokens)
        private set
    var systemPrompt by mutableStateOf(prefs.systemPrompt)
        private set
    var answerStyle by mutableStateOf(prefs.answerStyle)
    var webSearch by mutableStateOf(prefs.webSearch)
    var searchEngine by mutableStateOf(prefs.searchEngine)
    var bigTask by mutableStateOf(prefs.bigTask)
        private set
    var bigTaskSteps by mutableStateOf(prefs.bigTaskSteps)
        private set

    /** One-shot step count picked from the triangle next to the button; 0 = use the default. */
    var bigTaskStepsOnce by mutableStateOf(0)
        private set

    /** Block screenshots / recording of this window. */
    var secureScreen by mutableStateOf(prefs.secureScreen)
        private set
    var extremeMode by mutableStateOf(prefs.extremeMode)
        private set
    var extremeShizuku by mutableStateOf(ExtremeMode.ready())
    /** Human-readable result of the last verification pass. */
    var shizukuNote by mutableStateOf("")
        private set
    var extremeMethod by mutableStateOf(prefs.extremeMethod)
    var extremeSort by mutableStateOf(prefs.extremeSort)
        private set
    var webSync by mutableStateOf(prefs.webSync)
        private set

    /** Lock screen overlay: black page with the clock and the live token counter. */
    var lockScreen by mutableStateOf(false)
        private set
    var deepSearch by mutableStateOf(prefs.deepSearch)
        private set
    var pageReader by mutableStateOf(prefs.pageReader)
        private set
    var startNewChat by mutableStateOf(prefs.startNewChat)
        private set
    var autoLoadModel by mutableStateOf(prefs.autoLoadModel)
        private set
    var memLimitMb by mutableStateOf(prefs.memLimitMb)
        private set
    var profile by mutableStateOf<ModelProfile?>(null)
        private set
    val deviceRamMb: Int = readTotalRamMb()
    val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    var port by mutableStateOf(prefs.port)
        private set
    var apiToken by mutableStateOf(prefs.apiToken)
        private set
    var apiRunning by mutableStateOf(ApiState.running)
        private set
    var apiAddress by mutableStateOf(ApiState.address)
        private set

    var installed by mutableStateOf<List<InstalledModel>>(emptyList())
        private set
    var customs by mutableStateOf<List<CustomModel>>(emptyList())
        private set

    var history by mutableStateOf<List<Conversation>>(emptyList())
        private set

    var currentTitle by mutableStateOf(Str.get(R.string.new_chat))
        private set
    var currentId by mutableStateOf("")
        private set

    var loading by mutableStateOf(false)
        private set
    /** Which single file is currently being loaded; the model list highlights only this row. */
    var loadingPath by mutableStateOf("")
        private set
    var generating by mutableStateOf(false)
        private set

    var statusLine by mutableStateOf(Str.get(R.string.model_not_loaded))
        private set
    var modelReady by mutableStateOf(false)
        private set

    /** Model id used by OpenAI-compatible clients: the GGUF file name without extension. */
    val modelId: String
        get() = activePath.substringAfterLast('/').removeSuffix(".gguf")
            .ifBlank { "local-model" }
    var activePath by mutableStateOf("")
        private set
    var speedText by mutableStateOf("")
        private set

    val messages = mutableStateListOf<ChatMsg>()

    var downloads by mutableStateOf<Map<String, DlProgress>>(emptyMap())
        private set

    var hfBusy by mutableStateOf(false)
        private set
    var hfError by mutableStateOf<String?>(null)
        private set
    var hfRepos by mutableStateOf<List<HfRepo>>(emptyList())
        private set
    var hfFiles by mutableStateOf<List<HfFile>>(emptyList())
        private set
    var hfOpenRepo by mutableStateOf<String?>(null)
        private set

    // ---------------------------------------------------------------- voice state
    // Declared above `init`: Kotlin runs property initialisers in source order, and init()
    // touches these — putting them lower was what crashed 2.9.0 on launch.

    var voiceEnabled by mutableStateOf(prefs.voiceEnabled)
        private set
    var voiceMode by mutableStateOf(prefs.voiceMode)
        private set
    var voiceAutoSend by mutableStateOf(prefs.voiceAutoSend)
        private set

    /** 0 idle, 1 recording, 2 transcribing. */
    var voiceState by mutableStateOf(0)
        private set
    var voiceHint by mutableStateOf("")
        private set
    var voiceResult by mutableStateOf("")
        private set
    var voiceCancelArmed by mutableStateOf(false)
        private set
    var voiceInstalled by mutableStateOf(setOf<String>())
        private set
    var voiceDownloading by mutableStateOf<String?>(null)
        private set
    var voiceProgress by mutableStateOf(0f)
        private set

    private val capture = AudioCapture()
    private var speech: SpeechRecognizer? = null
    private var voiceStartAt = 0L

    private val cancelled = ConcurrentHashMap<String, Boolean>()
    private var current: Conversation? = null

    init {
        // 2.16.x stored a one-way exempt list; keep those choices as explicit "off" rows.
        if (prefs.extremeOff.isEmpty() && prefs.extremeWhitelist.isNotEmpty()) {
            prefs.extremeOff = prefs.extremeWhitelist
            prefs.extremeWhitelist = emptySet()
        }
        refreshModels()
        refreshVoice()
        refreshHistory()
        restoreLastConversation()
        if (prefs.autoLoadModel) autoLoadLast() else updateStatus()
        // The wireless-debugging port changes on every boot; re-find it instead of asking the user.
        if (prefs.extremeMode && prefs.adbAutoConnect) {
            Thread {
                // Wireless debugging sometimes needs a moment after boot, so give it three tries.
                var tries = 0
                while (tries < 3 && !com.emrys.mikan.core.adb.AdbShell.connected()) {
                    com.emrys.mikan.core.adb.AdbShell.connectAuto(app, 5_000)
                    tries++
                    if (tries < 3 && !com.emrys.mikan.core.adb.AdbShell.connected()) {
                        Thread.sleep(2_500)
                    }
                }
                refreshShizuku()
            }.apply { isDaemon = true }.start()
        }
        // Refresh the auto mirror at most once a day so a moved network gets the right source.
        if (prefs.hfSource == 0 &&
            (prefs.hfAutoBase.isBlank() ||
                System.currentTimeMillis() - prefs.hfAutoAt > 24 * 60 * 60 * 1000L)
        ) {
            detectMirror()
        }
    }

    /**
     * Resume the most recent conversation, or open a blank one when the user prefers that
     * (settings → 启动时新建对话, on by default).
     */
    private fun restoreLastConversation() {
        if (prefs.startNewChat) {
            newConversation(save = false)
            return
        }
        val last = history.firstOrNull { it.messages.isNotEmpty() }
        if (last == null) {
            newConversation(save = false)
            return
        }
        current = last
        loadMessages(last.messages)
        currentTitle = last.title
        currentId = last.id
    }

    /**
     * Rebuild the bubbles, carrying over the model name / speed / token count saved with each
     * reply. Messages written by older builds have no model recorded — they inherit the name of
     * the newest reply in the same conversation instead of showing a bare "本地模型".
     */
    private fun loadMessages(stored: List<StoredMessage>) {
        val known = stored.firstOrNull { it.modelName.isNotBlank() }?.modelName
            ?: current?.modelName.orEmpty()
        messages.clear()
        stored.forEach { m ->
            val msg = ChatMsg(m.role, m.content)
            msg.modelName = m.modelName.ifBlank { known }
            msg.tokens = m.tokens
            msg.avgSpeed = m.avgSpeed
            msg.seconds = m.seconds
            msg.sources = m.sources
            msg.files = m.files
            msg.reasoning = m.reasoning
            msg.thinkSeconds = m.thinkSeconds
            messages.add(msg)
        }
    }

    // ----------------------------------------------------------------- models

    fun refreshModels() {
        installed = store.installed()
        customs = store.loadCustoms()
        if (LlmEngine.loadedPath == null) profile = nextModelFile()?.let { fileProfile(it) }
    }

    /** The gguf the next load would use: the active one, else the newest installed. */
    private fun nextModelFile(): InstalledModel? =
        installed.firstOrNull { it.file.absolutePath == prefs.activeModelPath } ?: installed.firstOrNull()

    private fun engineProfile(): ModelProfile {
        val nCtx = LlmEngine.nCtx
        return ModelProfile(
            name = activeModelName,
            weightsMb = LlmEngine.modelBytes / 1048576f,
            paramsB = LlmEngine.paramBillions.toFloat(),
            kvKbPerToken = if (nCtx > 0) LlmEngine.stateBytes / 1024f / nCtx else 0f,
            measured = true
        )
    }

    /**
     * File-based estimate: weights are the gguf size, parameters come from the catalog label
     * (else size ÷ bits per weight guessed from the quant in the file name), KV per token from the
     * last real measurement of this file, else ~19 KB per billion parameters.
     */
    private fun fileProfile(m: InstalledModel): ModelProfile {
        val weightsMb = m.sizeBytes / 1048576f
        val label = Regex("([0-9.]+)\\s*[bB]").find(m.params)?.groupValues?.get(1)?.toFloatOrNull()
        val paramsB = label ?: weightsMb * 8f / bitsPerWeight(m) / 1024f
        val kv = cachedKvKb(m.file.name) ?: paramsB * KV_KB_PER_BILLION
        return ModelProfile(m.name, weightsMb, paramsB, kv, measured = false)
    }

    private fun bitsPerWeight(m: InstalledModel): Float {
        val q = (m.quant ?: m.file.name).lowercase(Locale.ROOT)
        return when {
            "q8" in q -> 8.5f
            "q6" in q -> 6.6f
            "q5" in q -> 5.5f
            "q4" in q -> 4.6f
            "q3" in q -> 3.5f
            "q2" in q -> 3.0f
            "f16" in q -> 16f
            else -> 4.6f
        }
    }

    private fun cachedKvKb(fileName: String): Float? =
        prefs.kvCache.split(';')
            .firstOrNull { it.startsWith("$fileName=") }
            ?.substringAfter('=')?.toFloatOrNull()

    private fun rememberKvKb(fileName: String, kb: Float) {
        if (kb <= 0f) return
        val kept = prefs.kvCache.split(';').filter { it.isNotBlank() && !it.startsWith("$fileName=") }
        prefs.kvCache = (kept + "$fileName=${String.format(Locale.ROOT, "%.3f", kb)}").joinToString(";")
    }

    val activeModelName: String
        get() = LlmEngine.loadedPath?.let { File(it).nameWithoutExtension } ?: ""

    /** The reply currently being generated, if any — used by the lock screen page. */
    val activeReply: ChatMsg?
        get() = messages.lastOrNull { it.role == "assistant" && it.streaming }
            ?: messages.lastOrNull { it.role == "assistant" }

    fun updateStatus() {
        val path = LlmEngine.loadedPath
        modelReady = path != null
        activePath = path ?: ""
        val tps = LlmEngine.tokensPerSecond
        speedText = if (tps > 0f) String.format(Locale.ROOT, "%.1f tok/s", tps) else ""
        if (path != null) profile = engineProfile()
        statusLine = when {
            loading -> Str.get(R.string.loading_prefix) + (loadingPath.takeIf { it.isNotBlank() }
                ?.let { File(it).nameWithoutExtension } ?: Str.get(R.string.model)) + "…"
            path == null -> if (installed.isEmpty()) Str.get(R.string.status_no_model) else Str.get(R.string.model_not_loaded)
            else -> buildString {
                append(File(path).nameWithoutExtension)
                if (LlmEngine.nCtx > 0) append(" · ").append(LlmEngine.nCtx)
                if (tps > 0f) append(" · ").append(speedText)
            }
        }
    }

    private fun autoLoadLast() {
        val p = prefs.activeModelPath
        if (p.isNotBlank() && File(p).exists()) loadModel(p) else updateStatus()
    }

    /** Estimated resident memory in MB: weights + KV cache for `ctx` + app/engine overhead. */
    fun estimateMemMb(ctx: Int): Int {
        val p = profile ?: return 0
        return (p.weightsMb + p.kvKbPerToken / 1024f * ctx + OVERHEAD_MB).toInt()
    }

    fun estimateSpeed(ctx: Int, threads: Int): String {
        val pb = profile?.paramsB ?: return "—"
        // Calibrated on this tablet: 1.5B Q4 at 4 threads ≈ 20 tok/s; decode scales roughly
        // with 1/params and sqrt-ish with threads until memory bandwidth saturates.
        var v = (31f / pb) * ((threads / 4f).pow(0.35f).coerceIn(0.3f, 1.5f)) / 1.05f
        val est = estimateMemMb(ctx).toFloat()
        if (est > deviceRamMb * 0.9f) v *= 0.15f
        else if (est > deviceRamMb * 0.78f) v *= 0.45f
        return "~%.1f tok/s".format(v)
    }

    fun updateMemLimit(v: Int) {
        memLimitMb = v.coerceIn(0, 8192)
        prefs.memLimitMb = memLimitMb
        // A lower cap only takes effect through the KV cache, so re-run the load path once
        // when the model in memory no longer fits.
        val path = LlmEngine.loadedPath ?: return
        if (generating || loading) return
        if (memLimitMb > 0 && estimateMemMb(LlmEngine.nCtx) > memLimitMb) {
            LlmEngine.unload()
            loadModel(path)
        }
    }

    /**
     * Loads, then checks the estimate against the user's memory cap. When the KV cache is what
     * pushes it over, the context is lowered to the largest 512-token step that still fits and
     * the model is reloaded once; weights alone over the cap is a hard failure.
     */
    private fun loadWithLimit(path: String, ctx: Int): Pair<String?, String?> {
        var err = LlmEngine.load(path, ctx, prefs.threads, 0)
        if (err != null || prefs.memLimitMb <= 0) return err to null
        val perToken = if (LlmEngine.nCtx > 0) LlmEngine.stateBytes / LlmEngine.nCtx else 0L
        val budget = prefs.memLimitMb.toLong() * 1048576L -
            LlmEngine.modelBytes - OVERHEAD_MB.toLong() * 1048576L
        if (budget <= 0L) {
            LlmEngine.unload()
            return Str.get(R.string.status_over_mem).format(prefs.memLimitMb / 1024f) to null
        }
        if (perToken <= 0L) return null to null
        val fit = ((budget / perToken).toInt() / 512 * 512).coerceIn(2048, 16384)
        if (fit >= LlmEngine.nCtx) return null to null
        err = LlmEngine.load(path, fit, prefs.threads, 0)
        if (err != null) return err to null
        return null to Str.get(R.string.status_ctx_reduced).format(
            prefs.memLimitMb / 1024f, fit / 1024
        )
    }

    fun loadModel(path: String) {
        if (loading) return
        val file = File(path)
        if (!file.exists()) {
            toast(Str.get(R.string.err_model_file_missing))
            return
        }
        loading = true
        loadingPath = path
        updateStatus()
        io.execute {
            val (err, note) = loadWithLimit(path, prefs.contextSize)
            main.post {
                loading = false
                loadingPath = ""
                if (err != null) {
                    toast(Str.get(R.string.load_failed, err))
                    updateStatus()
                } else {
                    prefs.activeModelPath = path
                    LlmEngine.clearConversation()
                    updateStatus()
                    profile = engineProfile()
                    profile?.let { if (it.kvKbPerToken > 0f) rememberKvKb(File(path).name, it.kvKbPerToken) }
                    if (note != null) toast(note)
                }
                refreshModels()
            }
        }
    }

    fun activate(model: InstalledModel) = loadModel(model.file.absolutePath)

    /**
     * Blocking model switch, used by the HTTP API: the request only returns once the weights are
     * in memory, so a client cannot race the loader by asking a question immediately after.
     * Returns null on success or a readable error.
     */
    fun switchModelBlocking(path: String): String? {
        val file = File(path)
        if (!file.exists()) return Str.get(R.string.err_model_file_missing)
        if (loading) return Str.get(R.string.err_other_loading)
        if (LlmEngine.loadedPath == path) return null
        if (generating) LlmEngine.stop()
        main.post { loading = true; loadingPath = path; updateStatus() }
        val (err, note) = loadWithLimit(path, prefs.contextSize)
        if (err == null) {
            prefs.activeModelPath = path
            LlmEngine.clearConversation()
        }
        main.post {
            loading = false
            loadingPath = ""
            updateStatus()
            refreshModels()
            toast(
                when {
                    err != null -> Str.get(R.string.load_failed, err)
                    note != null -> note
                    else -> Str.get(R.string.switched_to, file.nameWithoutExtension)
                }
            )
        }
        return err
    }

    fun unloadModel() {
        if (generating) LlmEngine.stop()
        LlmEngine.unload()
        prefs.activeModelPath = ""
        updateStatus()
        refreshModels()
    }

    fun deleteModel(model: InstalledModel) {
        val wasActive = LlmEngine.loadedPath == model.file.absolutePath
        if (wasActive) {
            LlmEngine.unload()
            prefs.activeModelPath = ""
        }
        store.delete(model.file)
        refreshModels()
        toast(Str.get(R.string.model_deleted, model.name))
    }

    fun importUri(uri: android.net.Uri) {
        toast(Str.get(R.string.importing))
        io.execute {
            try {
                val f = store.importUri(uri)
                main.post {
                    refreshModels()
                    toast(Str.get(R.string.import_done, f.name))
                    loadModel(f.absolutePath)
                }
            } catch (e: Exception) {
                main.post { toast(Str.get(R.string.import_failed, e.message ?: "")) }
            }
        }
    }

    // -------------------------------------------------------------- downloads

    fun downloadSpec(spec: ModelSpec) = startDownload(store.rewrite(spec.url), spec.fileName)

    fun downloadHfFile(repoId: String, file: HfFile) =
        startDownload(store.downloadUrl(repoId, file.name), file.name)

    fun startDownload(url: String, fileName: String) {
        if (downloads.containsKey(fileName)) return
        cancelled[fileName] = false
        downloads = downloads + (fileName to DlProgress(0, 0))
        net.execute {
            try {
                store.download(
                    url,
                    store.fileFor(fileName),
                    { done, total ->
                        main.post { downloads = downloads + (fileName to DlProgress(done, total)) }
                    },
                    { cancelled[fileName] == true }
                )
                main.post {
                    downloads = downloads - fileName
                    refreshModels()
                    toast(Str.get(R.string.download_done, fileName))
                    if (LlmEngine.loadedPath == null) loadModel(store.fileFor(fileName).absolutePath)
                }
            } catch (e: Exception) {
                main.post {
                    downloads = downloads - fileName
                    toast(Str.get(R.string.download_failed_fmt, e.message ?: ""))
                    refreshModels()
                }
            }
        }
    }

    fun cancelDownload(fileName: String) {
        cancelled[fileName] = true
    }

    // ------------------------------------------------------------ huggingface

    fun searchHf(query: String) {
        if (query.isBlank()) return
        hfBusy = true
        hfError = null
        hfOpenRepo = null
        hfFiles = emptyList()
        net.execute {
            try {
                val repos = store.searchRepos(query)
                main.post {
                    hfRepos = repos
                    hfBusy = false
                }
            } catch (e: Exception) {
                main.post {
                    hfError = e.message ?: Str.get(R.string.search_failed)
                    hfBusy = false
                }
            }
        }
    }

    fun openHfRepo(repoId: String) {
        hfBusy = true
        hfError = null
        net.execute {
            try {
                val files = store.listRepoFiles(repoId)
                main.post {
                    hfFiles = files
                    hfOpenRepo = repoId
                    hfBusy = false
                }
            } catch (e: Exception) {
                main.post {
                    hfError = e.message ?: Str.get(R.string.hf_list_failed)
                    hfBusy = false
                }
            }
        }
    }

    fun closeHfRepo() {
        hfOpenRepo = null
        hfFiles = emptyList()
    }

    fun resetHf() {
        hfRepos = emptyList()
        hfFiles = emptyList()
        hfOpenRepo = null
        hfError = null
        hfBusy = false
    }

    // ------------------------------------------------------------------- voice

    fun refreshVoice() {
        voiceInstalled = VoiceStore.MODELS.filter { voiceStore.isInstalled(it) }.map { it.id }.toSet()
    }

    fun updateVoiceEnabled(on: Boolean) {
        voiceEnabled = on
        prefs.voiceEnabled = on
        if (!on) cancelVoice()
    }

    fun updateVoiceMode(v: Int) {
        voiceMode = v.coerceIn(0, 2)
        prefs.voiceMode = voiceMode
    }

    fun updateVoiceAutoSend(on: Boolean) {
        voiceAutoSend = on
        prefs.voiceAutoSend = on
    }

    fun setCancelArmed(armed: Boolean) {
        if (voiceCancelArmed != armed) voiceCancelArmed = armed
    }

    /** Press down on the mic. */
    fun startHold() {
        if (!voiceEnabled || voiceState != 0) return
        val useSystem = when (voiceMode) {
            1 -> true
            2 -> false
            else -> systemUsable()
        }
        voiceCancelArmed = false
        voiceStartAt = System.currentTimeMillis()
        if (useSystem) startSystemVoice() else startLocalVoice()
    }

    /** Release. cancel = slid up past the threshold. */
    fun endHold(cancel: Boolean) {
        if (voiceState != 1) return
        voiceCancelArmed = false
        if (cancel) {
            cancelVoice()
            toast(Str.get(R.string.cancelled))
            return
        }
        if (speech != null) {
            voiceHint = Str.get(R.string.voice_recognizing)
            runCatching { speech?.stopListening() }
        } else {
            stopLocalVoice()
        }
    }

    fun cancelVoice() {
        runCatching { speech?.cancel() }
        runCatching { speech?.destroy() }
        speech = null
        capture.cancel()
        voiceState = 0
        voiceHint = ""
        voiceCancelArmed = false
    }

    fun clearVoiceResult() {
        voiceResult = ""
    }

    private fun systemUsable(): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(app)) return false
        val cm = app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun startSystemVoice(attempt: Int = 0) {
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            startLocalVoice()
            return
        }
        val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(app) }.getOrNull()
        if (sr == null) {
            startLocalVoice()
            return
        }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { voiceHint = Str.get(R.string.voice_hint_slide) }
            override fun onBeginningOfSpeech() { voiceHint = Str.get(R.string.voice_hint_slide) }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { voiceHint = Str.get(R.string.voice_recognizing) }
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (!t.isNullOrBlank() && !voiceCancelArmed) voiceHint = t
            }

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                val cost = (System.currentTimeMillis() - voiceStartAt) / 1000f
                finishSystem()
                deliverVoice(text, Str.get(R.string.voice_source_system, cost))
            }

            override fun onError(error: Int) {
                finishSystem()
                val transient = error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                if (transient && attempt < 1) {
                    voiceState = 1
                    main.postDelayed({
                        if (voiceState == 1) startSystemVoice(attempt + 1)
                    }, 350)
                    return
                }
                val networkish = error == SpeechRecognizer.ERROR_NETWORK ||
                    error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_SERVER
                if (voiceMode == 0 && networkish && voiceInstalled.isNotEmpty()) {
                    voiceHint = Str.get(R.string.voice_fallback_offline)
                    startLocalVoice()
                } else {
                    voiceState = 0
                    voiceHint = ""
                    toast(systemErrorText(error))
                }
            }
        })
        speech = sr
        voiceState = 1
        voiceHint = Str.get(R.string.voice_hint_slide)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        main.postDelayed({
            if (speech !== sr) return@postDelayed
            runCatching { sr.startListening(intent) }.onFailure {
                finishSystem()
                voiceState = 0
                voiceHint = ""
                toast(Str.get(R.string.voice_start_failed))
            }
        }, if (attempt == 0) 120L else 220L)
    }

    private fun finishSystem() {
        runCatching { speech?.cancel() }
        runCatching { speech?.destroy() }
        speech = null
    }

    private fun systemErrorText(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> Str.get(R.string.voice_err_mic_busy)
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> Str.get(R.string.voice_err_permission)
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            Str.get(R.string.voice_err_offline)
        SpeechRecognizer.ERROR_NO_MATCH -> Str.get(R.string.voice_err_no_match)
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Str.get(R.string.voice_err_no_speech)
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> Str.get(R.string.voice_err_busy)
        SpeechRecognizer.ERROR_SERVER -> Str.get(R.string.voice_err_service)
        SpeechRecognizer.ERROR_CLIENT -> Str.get(R.string.voice_err_client)
        else -> Str.get(R.string.voice_err_code, error)
    }

    private fun startLocalVoice() {
        val model = voiceStore.installed()
        if (model == null) {
            voiceState = 0
            toast(Str.get(R.string.voice_no_offline_model))
            return
        }
        if (!VoiceEngine.available) {
            voiceState = 0
            toast(Str.get(R.string.voice_unavailable))
            return
        }
        if (!capture.start()) {
            voiceState = 0
            toast(Str.get(R.string.voice_err_mic_open))
            return
        }
        voiceState = 1
        voiceHint = Str.get(R.string.voice_hint_slide)
        // Hard cap: a stuck finger should not turn one sentence into 30 s of audio.
        main.postDelayed({
            if (voiceState == 1 && speech == null) endHold(false)
        }, 30_000)
    }

    private fun stopLocalVoice() {
        val pcm = capture.stop()
        val secs = pcm.size / 16_000f
        if (pcm.size < 4_800) {
            voiceState = 0
            voiceHint = ""
            toast(Str.get(R.string.voice_too_short, secs))
            return
        }
        val model = voiceStore.installed() ?: run {
            voiceState = 0
            voiceHint = ""
            return
        }
        voiceState = 2
        voiceHint = Str.get(R.string.voice_transcribing, secs)
        val path = voiceStore.path(model)
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        io.execute {
            val t0 = System.currentTimeMillis()
            val err = VoiceEngine.load(path)
            val loadMs = System.currentTimeMillis() - t0
            if (err != null) {
                main.post { voiceState = 0; voiceHint = ""; toast(Str.get(R.string.voice_offline_failed, err)) }
                return@execute
            }
            val t1 = System.currentTimeMillis()
            val text = VoiceEngine.transcribe(pcm, threads, "")   // "" = auto language
            val asrMs = System.currentTimeMillis() - t1
            val note = Str.get(R.string.voice_timing, loadMs, asrMs, secs)
            main.post {
                voiceState = 0
                if (text.isBlank()) {
                    voiceHint = ""
                    toast(Str.get(R.string.voice_no_match_note, note))
                } else {
                    deliverVoice(text, note)
                }
            }
        }
    }

    private fun deliverVoice(text: String, note: String) {
        voiceState = 0
        val clean = text.trim()
        voiceHint = note
        main.postDelayed({ if (voiceState == 0) voiceHint = "" }, 3000)
        if (clean.isBlank()) {
            toast(Str.get(R.string.voice_err_no_match))
            return
        }
        voiceResult = clean
    }

    // ------------------------------------------------------------ voice models

    fun downloadVoiceModel(m: VoiceStore.VoiceModel) {
        if (voiceDownloading != null) return
        voiceDownloading = m.fileName
        voiceProgress = 0f
        net.execute {
            val err = voiceStore.download(
                m,
                { done, total -> if (total > 0) main.post {
                    voiceProgress = (done.toFloat() / total).coerceIn(0f, 1f)
                } },
                { false }
            )
            main.post {
                voiceDownloading = null
                voiceProgress = 0f
                refreshVoice()
                if (err == null) toast(Str.get(R.string.voice_model_ready, m.name)) else if (err != "已取消" && err != Str.get(R.string.action_cancel)) toast(Str.get(R.string.download_failed_fmt, err))
            }
        }
    }

    fun deleteVoiceModel(m: VoiceStore.VoiceModel) {
        voiceStore.delete(m)
        refreshVoice()
        toast(Str.get(R.string.model_deleted, m.name))
    }

    // ------------------------------------------------------------------- chat

    fun newConversation(save: Boolean = true) {
        if (generating) stopGenerating()
        if (save) saveCurrent()
        val c = Conversation.new()
        current = c
        messages.clear()
        clearAttachments()
        currentTitle = c.title
        currentId = c.id
        // reset off the main thread: it waits for any in-flight generation to unwind
        io.execute { LlmEngine.clearConversation() }
        refreshHistory()
    }

    fun openConversation(c: Conversation) {
        if (generating) stopGenerating()
        saveCurrent()
        current = c
        loadMessages(c.messages)
        clearAttachments()
        currentTitle = c.title
        currentId = c.id
        // reset off the main thread: it waits for any in-flight generation to unwind
        io.execute { LlmEngine.clearConversation() }
    }

    fun deleteConversation(id: String) {
        convStore.delete(id)
        if (current?.id == id) {
            current = null
            messages.clear()
            newConversation(save = false)
        } else {
            refreshHistory()
        }
    }

    fun clearAllConversations() {
        if (generating) stopGenerating()
        convStore.clearAll()
        current = null
        messages.clear()
        newConversation(save = false)
        refreshHistory()
        toast(Str.get(R.string.history_cleared))
    }

    fun refreshHistory() {
        history = convStore.list()
    }

    private fun saveCurrent() {
        val c = current ?: return
        if (messages.isEmpty()) return
        val stored = messages
            .filter { it.content.isNotBlank() }
            .map {
                StoredMessage(
                    role = it.role,
                    content = it.content,
                    modelName = it.modelName,
                    tokens = it.tokens,
                    avgSpeed = it.avgSpeed,
                    seconds = it.seconds,
                    sources = it.sources,
                    files = it.files,
                    reasoning = it.reasoning,
                    thinkSeconds = it.thinkSeconds
                )
            }
        if (stored.isEmpty()) return
        val title = if (c.title == Str.get(R.string.new_chat) || c.title.isBlank()) convStore.deriveTitle(stored) else c.title
        val lastModel = stored.lastOrNull { it.modelName.isNotBlank() }?.modelName.orEmpty()
        val updated = c.copy(
            title = title,
            updatedAt = System.currentTimeMillis(),
            messages = stored,
            modelName = lastModel.ifBlank { c.modelName }
        )
        current = updated
        currentTitle = title
        convStore.save(updated)
        history = convStore.list()
    }

    // ------------------------------------------------------------ attachments

    fun attachFile(uri: android.net.Uri) {
        if (attaching) return
        attaching = true
        io.execute {
            val result = DocText.attach(app, uri)
            main.post {
                attaching = false
                result.onSuccess { doc ->
                    attachments = attachments.filter { it.name != doc.name } + doc
                }.onFailure { toast(it.message ?: Str.get(R.string.read_failed)) }
            }
        }
    }

    fun removeAttachment(name: String) {
        attachments = attachments.filter { it.name != name }
    }

    private fun clearAttachments() {
        attachments = emptyList()
    }

    /**
     * Builds the block that goes in front of the question. The document text is cut to a share of
     * the context window; when the question is about vocabulary, the word list goes first so a
     * 1.5B model gets the counts instead of having to scan 20 000 characters.
     */
    private fun attachmentBlock(question: String): String {
        if (attachments.isEmpty()) return ""
        val nCtx = if (LlmEngine.nCtx > 0) LlmEngine.nCtx else contextSize
        var budget = (nCtx * 0.5f).toInt()
        val wantsWords = WORD_INTENT.containsMatchIn(question)
        if (wantsWords) budget = (budget * 0.72f).toInt()

        val sb = StringBuilder()
        if (wantsWords) {
            val merged = attachments
                .flatMap { it.words }
                .groupBy { it.word }
                .map { (w, list) -> DocWord(w, list.sumOf { it.count }) }
                .sortedWith(compareByDescending<DocWord> { it.count }.thenBy { it.word })
                .take(80)
            sb.append(Str.get(R.string.doc_words_header))
            sb.append(if (merged.isEmpty()) Str.get(R.string.doc_no_words) else merged.joinToString("，") { "${it.word}×${it.count}" })
            sb.append("\n")
        }

        val per = (budget / attachments.size).coerceAtLeast(120)
        attachments.forEachIndexed { i, a ->
            val (body, dropped) = fitText(a.text, per)
            sb.append(Str.get(R.string.doc_file_header, if (attachments.size > 1) " ${i + 1}" else "", a.name))
            sb.append("\"\"\"\n").append(body.trim()).append("\n\"\"\"\n")
            if (dropped > 0) sb.append(Str.get(R.string.doc_dropped, dropped))
        }
        return sb.toString().trim()
    }

    fun send(text: String) {
        val typed = text.trim()
        if ((typed.isEmpty() && attachments.isEmpty()) || generating || loading) return
        if (!LlmEngine.isLoaded) {
            toast(Str.get(R.string.load_model_first))
            return
        }
        // A file with no question still deserves an answer: ask for a summary of it.
        val body = typed.ifEmpty { Str.get(R.string.doc_default_question) }

        // "详细一点" / "继续" / "举个例子" carry no new topic: searching them returns
        // dictionary pages for the instruction itself, which is pure noise.
        val priorUserTurns = messages.count { it.role == "user" }
        val followUp = priorUserTurns > 0 && isFollowUp(body)

        val ask = ChatMsg("user", body)
        ask.files = attachments.map { it.name }
        messages.add(ask)
        val fileBlock = attachmentBlock(body)
        val reply = ChatMsg("assistant", "")
        reply.modelName = activeModelName
        reply.streaming = true
        // Search follows the switch only: the user decides per message, no guessing from the wording.
        val useSearch = webSearch
        val useBigTask = bigTask
        reply.searching = useSearch && !useBigTask
        messages.add(reply)

        val basePayload = buildPayload(followUp = followUp, lastUserExtra = fileBlock)
        val contextHint = searchContext()
        val params = genParams()
        generating = true
        bigTaskCancelled = false
        updateStatus()

        io.execute {
            try {
                freeMemoryIfNeeded()
                if (useBigTask) {
                    runBigTask(body, reply, useSearch, fileBlock)
                    main.post { finishReply(reply, null) }
                    return@execute
                }
                var hits: List<SearchHit> = emptyList()
                if (useSearch) {
                    var gaveUp = false
                    if (deepSearch) {
                        val out = DeepSearch.run(
                            body, prefs.searchEngine, prefs.searxUrl, prefs.searchCount,
                            contextHint, prefs.pageReader, prefs.searchRounds
                        ) { st -> main.post { reply.stage = st } }
                        hits = out.hits
                        gaveUp = out.exhausted
                    } else {
                        // A follow-up often starts with "？不是…" — strip the punctuation, keep
                        // both the new detail and the topic, or the engine searches for noise.
                        val ask = body.trimStart('？', '?', '，', ',', '。', ' ')
                        val q = if (contextHint.isBlank()) ask else "$ask $contextHint"
                        hits = WebSearch.search(q, prefs.searchEngine, prefs.searxUrl, prefs.searchCount)
                        gaveUp = hits.isEmpty()
                    }
                    main.post {
                        reply.sources = hits
                        reply.searching = false
                        reply.stage = ""
                        reply.noResults = gaveUp
                    }
                }
                val payload = withSources(basePayload, hits, searched = useSearch)
                main.post { reply.thinking = true }
                val split = ThinkSplitter(
                    onThink = { t -> main.post { reply.reasoning += t } },
                    onBody = { t ->
                        main.post {
                            reply.content += t
                            if (reply.thinkOpen && reply.reasoning.isNotBlank()) reply.thinkOpen = false
                        }
                    }
                )
                LlmEngine.generate(payload, params) { piece ->
                    split.feed(piece)
                    main.post {
                        reply.tokens = LlmEngine.liveTokens
                        reply.liveSpeed = LlmEngine.liveSpeed()
                        if (messages.size > 0) updateStatus()
                    }
                }
                split.finish()
                main.post { finishReply(reply, null) }
            } catch (t: Throwable) {
                main.post { finishReply(reply, t.message ?: Str.get(R.string.generate_failed)) }
            }
        }
    }

    /**
     * Big-task mode. One task the small model cannot do in a single shot becomes a sequence of steps
     * it can do one at a time: step 1 splits the deliverable into K parts, every later step produces
     * exactly one part, and the parts are joined in order. Nothing is rewritten in a later step and
     * nothing is boiled down at the end.
     */
    private fun runBigTask(question: String, reply: ChatMsg, useSearch: Boolean, fileBlock: String) {
        val started = System.currentTimeMillis()
        val total = if (bigTaskStepsOnce > 0) bigTaskStepsOnce else bigTaskSteps
        pickBigTaskStepsOnce(0)
        val creative = DeepThink.isCreative(question)

        main.post {
            reply.steps.clear()
            reply.planTitle = if (useSearch) Str.get(R.string.plan_title_search) else Str.get(R.string.deep_think)
            reply.planOpen = true
            reply.thinking = true
            reply.thinkOpen = true
        }

        var snippets = ""
        if (useSearch) {
            val hits = runCatching {
                WebSearch.search(question.take(120), prefs.searchEngine, prefs.searxUrl, 4)
            }.getOrDefault(emptyList())
            if (hits.isNotEmpty()) {
                main.post { reply.sources = (reply.sources + hits).distinctBy { it.url } }
                snippets = snippetBlock(hits, 500)
            }
        }

        DeepThink.Stopped.set(bigTaskCancelled)
        val sink = object : DeepThink.Sink {
            override fun onPhase(text: String) {
                main.post { reply.planTitle = text }
            }

            override fun onPlan(parts: List<String>, creativePlan: Boolean) {
                val unit = if (creativePlan) Str.get(R.string.unit_section) else Str.get(R.string.unit_part)
                main.post {
                    reply.steps.clear()
                    reply.steps.add(
                        PlanStep(if (creativePlan) Str.get(R.string.plan_steps_sections, parts.size) else Str.get(R.string.plan_steps_parts, parts.size))
                    )
                    reply.steps[0].status = 2
                    parts.forEachIndexed { i, o -> reply.steps.add(PlanStep(Str.get(R.string.plan_step_item, i + 1, unit, o))) }
                    reply.planTitle = Str.get(R.string.plan_count_simple, parts.size, unit)
                }
            }

            override fun onStep(index: Int, status: Int) {
                main.post { reply.steps.getOrNull(index)?.status = status }
            }

            override fun onReasoning(delta: String) {
                main.post {
                    reply.reasoning += delta
                    if (reply.content.isNotBlank() && reply.thinkOpen) reply.thinkOpen = false
                }
            }

            override fun onAnswer(text: String) {
                main.post {
                    reply.content = text
                    if (reply.content.isNotBlank() && reply.thinkOpen) reply.thinkOpen = false
                }
            }

            override fun onTokens(total: Int) {
                main.post { reply.tokens = total }
            }
        }

        val ctx = if (LlmEngine.nCtx > 0) LlmEngine.nCtx else contextSize
        val result = runCatching {
            DeepThink.run(question, total, maxTokens, ctx, snippets, sink)
        }.getOrNull()

        main.post {
            val content = result?.content.orEmpty()
            if (content.isBlank() && result == null) {
                // The model refused to split the task: answer in one go instead of faking steps.
                reply.steps.clear()
                reply.planTitle = ""
            } else if (!content.isBlank()) {
                reply.content = content
            } else {
                reply.content = Str.get(R.string.empty_body_1) +
                    Str.get(R.string.empty_body_2)
                reply.failed = true
            }
            if (result != null && result.tokens > 0) reply.tokens = result.tokens
            val sec = ((System.currentTimeMillis() - started) / 1000).toInt()
            reply.thinking = false
            reply.thinkOpen = false
            reply.thinkSeconds = sec
            reply.planTitle = if (bigTaskCancelled) Str.get(R.string.state_stopped_plan) else if (reply.planTitle.isBlank()) "" else Str.get(R.string.state_done)
            reply.planSeconds = sec
            reply.planOpen = false
        }
    }

    /** Single-shot answer used when the plan comes back unusable. */
    private fun answerPlain(reply: ChatMsg, useSearch: Boolean, fileBlock: String) {
        var hits: List<SearchHit> = emptyList()
        if (useSearch) {
            val q = messages.lastOrNull { it.role == "user" }?.content.orEmpty()
            hits = runCatching {
                WebSearch.search(q, prefs.searchEngine, prefs.searxUrl, prefs.searchCount)
            }.getOrDefault(emptyList())
            main.post {
                reply.sources = hits
                reply.noResults = hits.isEmpty()
            }
        }
        val payload = withSources(buildPayload(lastUserExtra = fileBlock), hits, searched = useSearch)
        main.post { reply.thinking = true }
        val split = ThinkSplitter(
            onThink = { t -> main.post { reply.reasoning += t } },
            onBody = { t ->
                main.post {
                    reply.content += t
                    if (reply.reasoning.isNotBlank()) reply.thinkOpen = false
                }
            }
        )
        LlmEngine.generate(payload, genParams()) { piece ->
            split.feed(piece)
            main.post {
                reply.tokens = LlmEngine.liveTokens
                reply.liveSpeed = LlmEngine.liveSpeed()
            }
        }
        split.finish()
    }

    private fun snippetBlock(hits: List<SearchHit>, budget: Int): String {
        if (hits.isEmpty()) return ""
        val sb = StringBuilder(Str.get(R.string.web_material_header))
        var left = budget
        hits.forEachIndexed { i, h ->
            val line = "[${i + 1}] ${h.title}\n${h.snippet}\n"
            if (line.length > left) return@forEachIndexed
            left -= line.length
            sb.append(line)
        }
        return sb.toString()
    }

    fun regenerate() {
        if (generating) return
        val lastUser = messages.indexOfLast { it.role == "user" }
        if (lastUser < 0) return
        val prompt = messages[lastUser].content
        while (messages.size > lastUser) messages.removeAt(messages.size - 1)
        send(prompt)
    }

    private fun finishReply(reply: ChatMsg, error: String?) {
        reply.streaming = false
        reply.avgSpeed = if (error == null) LlmEngine.tokensPerSecond else 0f
        reply.tokens = LlmEngine.liveTokens
        if (reply.avgSpeed > 0f && reply.tokens > 0) {
            reply.seconds = reply.tokens / reply.avgSpeed
        }
        if (error != null) {
            reply.failed = true
            if (reply.content.isBlank()) reply.content = Str.get(R.string.error_prefix, error)
        } else if (reply.content.isBlank()) {
            reply.content = Str.get(R.string.empty_output_1) + Str.get(R.string.empty_output_2)
            reply.failed = true
        }
        reply.thinking = false
        if (reply.reasoning.isNotBlank()) {
            reply.thinkOpen = false
            if (reply.thinkSeconds == 0) reply.thinkSeconds = reply.seconds.toInt()
        }
        generating = false
        restoreExtreme()
        saveCurrent()
        updateStatus()
    }

    /** Extreme mode: stop the waiting apps before the first token so the model gets the RAM. */
    private fun freeMemoryIfNeeded() {
        if (!prefs.extremeMode) return
        if (!ExtremeMode.ready()) {
            com.emrys.mikan.core.adb.AdbShell.connectAuto(app, 5_000)
        }
        if (!ExtremeMode.ready()) {
            main.post { extremeStatus = Str.get(R.string.extreme_skipped) }
            return
        }
        val disable = prefs.extremeMethod == ExtremeMode.METHOD_DISABLE
        val freed = runCatching {
            ExtremeMode.release(app, prefs.extremeOn, prefs.extremeOff, disable)
        }.getOrNull()
        if (freed == null) {
            main.post { extremeStatus = Str.get(R.string.extreme_failed) }
            return
        }
        if (disable) disabledThisRun = ExtremeMode.lastDisabled(app)
        main.post {
            extremeStatus = Str.get(R.string.extreme_stopped_apps, freed.stopped) +
                if (freed.freedMb > 0) Str.get(R.string.extreme_freed_mem, freed.freedMb) else ""
        }
    }

    /** Re-enables packages that extreme mode disabled, once the run is over. */
    private fun restoreExtreme() {
        if (disabledThisRun.isEmpty()) return
        val done = disabledThisRun
        disabledThisRun = emptySet()
        net.execute { runCatching { ExtremeMode.restore(app, done) } }
    }

    fun stopGenerating() {
        bigTaskCancelled = true
        LlmEngine.stop()
    }

    /** Fold the retrieved snippets into the system prompt, capped so 1.5B context stays usable. */
    private fun withSources(
        payload: List<ChatMessage>,
        hits: List<SearchHit>,
        searched: Boolean = false
    ): List<ChatMessage> {
        if (payload.isEmpty()) return payload
        if (hits.isEmpty()) {
            if (!searched) return payload
            // The web gave us nothing this time. Say so in the prompt so the model stops
            // half-answering from imaginary sources and just uses what it knows.
            val note = Str.get(R.string.search_none_note) + Str.get(R.string.search_none_rule)
            val head = payload.first()
            return listOf(head.copy(content = head.content + note)) + payload.drop(1)
        }
        val block = StringBuilder()
        block.append(Str.get(R.string.apiweb_material_note))
        var budget = 2400
        hits.forEachIndexed { i, h ->
            val line = "[${i + 1}] ${h.title}\n${h.snippet}\n"
            if (line.length > budget) return@forEachIndexed
            budget -= line.length
            block.append(line)
        }
        block.append(Str.get(R.string.apiweb_answer_rule))
        block.append(Str.get(R.string.search_answer_rule))
        val head = payload.first()
        return listOf(head.copy(content = head.content + block.toString())) + payload.drop(1)
    }

    /** Short, contentless instructions that must not become search queries. */
    private fun isFollowUp(t: String): Boolean {
        val s = t.trim().replace(Regex("\\s+"), "")
        // A question mark means the user is asking something new ("不是沈阳的吗？"), not
        // asking to expand the previous answer — that must go through search again.
        if (s.contains("?") || s.contains("？")) return false
        if (s.length > 14) return false
        val cues = listOf(
            "详细", "具体", "展开", "细分", "再说", "多说", "细说", "讲讲", "接着",
            "继续", "然后呢", "还有呢", "举个", "例子", "为什么", "怎么理解", "啥意思",
            "简单点", "简短", "缩短", "长一点", "短一点", "总结", "翻译", "换一个"
        )
        return cues.any { s.contains(it) }
    }

    /** Last exchange, used so a search keeps the topic instead of the bare follow-up words. */
    private fun searchContext(): String =
        messages.filter { it.role == "user" }.dropLast(1).lastOrNull()
            ?.content?.take(60).orEmpty()

    private fun buildPayload(followUp: Boolean = false, lastUserExtra: String = ""): List<ChatMessage> {
        val out = ArrayList<ChatMessage>()
        var sys = (systemPrompt.trim() + styleSuffix()).trim()
        if (followUp) {
            sys = (sys + Str.get(R.string.followup_rule_prefix) + Str.get(R.string.followup_rule)).trim()
        }
        if (lastUserExtra.isNotBlank()) {
            sys = (sys + Str.get(R.string.doc_prompt_1) + Str.get(R.string.doc_prompt_2)).trim()
        }
        if (sys.isNotEmpty()) out.add(ChatMessage("system", sys))

        // Keep the whole prompt inside the window: newest messages first, drop the oldest ones.
        val nCtx = if (LlmEngine.nCtx > 0) LlmEngine.nCtx else contextSize
        var budget = (nCtx * 0.9f).toInt() - maxTokens.coerceAtMost(nCtx / 3) - 96 - estimateTokens(sys)
        val lastUser = messages.indexOfLast { it.role == "user" && it.content.isNotBlank() && !it.failed }
        val kept = ArrayList<ChatMessage>()
        for (i in messages.indices.reversed()) {
            val m = messages[i]
            if (m.content.isBlank() || m.failed || m.streaming) continue
            var content = m.content
            if (i == lastUser && lastUserExtra.isNotBlank()) content = lastUserExtra + "\n\n" + content
            val cost = estimateTokens(content) + 8
            if (cost > budget && i != lastUser) break
            kept.add(ChatMessage(m.role, content))
            budget -= cost
        }
        kept.reverse()
        out.addAll(kept)
        return out
    }

    /** Rough token count: ~1 per CJK character, ~4 ASCII characters per token. */
    private fun estimateTokens(s: String): Int {
        if (s.isEmpty()) return 0
        var ascii = 0
        var wide = 0
        for (ch in s) {
            if (ch.code < 128) ascii++ else if (!ch.isWhitespace()) wide++
        }
        return ascii / 4 + wide + 1
    }

    /** Cuts [text] so it costs at most [tokenBudget] tokens; returns the text and what was left out. */
    private fun fitText(text: String, tokenBudget: Int): Pair<String, Int> {
        if (tokenBudget <= 0) return "" to text.length
        if (estimateTokens(text) <= tokenBudget) return text to 0
        var lo = 0
        var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (estimateTokens(text.substring(0, mid)) <= tokenBudget) lo = mid else hi = mid - 1
        }
        return text.substring(0, lo) to (text.length - lo)
    }

    private fun styleSuffix(): String = when (answerStyle) {
        0 -> Str.get(R.string.style_brief_prompt)
        2 -> Str.get(R.string.style_detailed_prompt)
        else -> ""
    }

    fun genParams() = GenParams(
        maxTokens = maxTokens,
        temperature = temperature,
        topP = topP,
        topK = topK,
        repeatPenalty = repeatPenalty
    )

    // -------------------------------------------------------------- settings

    /** The caller recreates the activity on Android 12 and below; 13+ does it by itself. */
    fun updateLang(tag: String) {
        lang = tag
        Lang.set(app, tag)
    }

    fun updateTheme(mode: Int) {
        themeMode = mode
        prefs.themeMode = mode
    }

    fun updateHfSource(v: Int) {
        hfSource = v
        prefs.hfSource = v
        hfBase = store.hfBase
        resetHf()
        if (v == 0) detectMirror()
    }

    fun updateHfCustomBase(base: String) {
        prefs.hfCustomBase = base
        hfSource = 3
        prefs.hfSource = 3
        hfBase = store.hfBase
        resetHf()
    }

    /** Resolves the auto source off the main thread; UI keeps using the cached value. */
    fun detectMirror() {
        if (mirrorBusy) return
        mirrorBusy = true
        net.execute {
            val base = runCatching { store.detectBestBase() }.getOrDefault(store.hfBase)
            prefs.hfAutoBase = base
            prefs.hfAutoAt = System.currentTimeMillis()
            main.post {
                mirrorBusy = false
                hfBase = store.hfBase
            }
        }
    }

    fun updateContextSize(v: Int) {
        contextSize = v
        prefs.contextSize = v
        val path = LlmEngine.loadedPath ?: return
        LlmEngine.unload()
        loadModel(path)
    }

    fun updateThreads(v: Int) {
        threads = v
        prefs.threads = v
        val path = LlmEngine.loadedPath ?: return
        LlmEngine.unload()
        loadModel(path)
    }

    fun updateTemperature(v: Float) { temperature = v; prefs.temperature = v }
    fun updateTopP(v: Float) { topP = v; prefs.topP = v }
    fun updateTopK(v: Int) { topK = v; prefs.topK = v }
    fun updateRepeatPenalty(v: Float) { repeatPenalty = v; prefs.repeatPenalty = v }
    fun updateMaxTokens(v: Int) { maxTokens = v; prefs.maxTokens = v }

    fun updateWebSearch(v: Boolean) {
        webSearch = v
        prefs.webSearch = v
    }

    fun updateBigTaskSteps(n: Int) {
        bigTaskSteps = n.coerceIn(2, 6)
        prefs.bigTaskSteps = bigTaskSteps
    }

    fun pickBigTaskStepsOnce(n: Int) {
        bigTaskStepsOnce = n.coerceIn(0, 6)
    }

    fun updateSecureScreen(v: Boolean) {
        secureScreen = v
        prefs.secureScreen = v
    }

    fun updateExtremeMode(v: Boolean) {
        extremeMode = v
        prefs.extremeMode = v
        refreshShizuku()
        // Turning the feature on is the moment the user expects to be told how to get shell access.
        if (v && !ExtremeMode.ready()) toast(Str.get(R.string.adb_pair_first))
    }

    var adbAuto by mutableStateOf(prefs.adbAutoConnect)
        private set

    fun updateAdbAuto(v: Boolean) {
        adbAuto = v
        prefs.adbAutoConnect = v
        if (v) refreshShizuku()
    }

    fun updateExtremeMethod(m: Int) {
        extremeMethod = m.coerceIn(0, 1)
        prefs.extremeMethod = extremeMethod
    }

    fun updateWebSync(v: Boolean) {
        webSync = v
        prefs.webSync = v
    }

    /** Verified state: a shell channel exists (own ADB link first, Shizuku as fallback) and answers. */
    fun refreshShizuku() {
        Thread {
            if (!com.emrys.mikan.core.adb.AdbShell.connected()) {
                com.emrys.mikan.core.adb.AdbShell.connectAuto(app, 4_000)
            }
            if (com.emrys.mikan.core.adb.AdbShell.connected()) {
                val probe = com.emrys.mikan.core.adb.AdbShell.output("echo mikan-ok", 6000).trim()
                val ok = probe.startsWith("mikan-ok")
                main.post {
                    extremeShizuku = ok
                    shizukuNote = if (ok) Str.get(R.string.adb_connected_prefix) + com.emrys.mikan.core.adb.AdbShell.address() + "）"
                    else Str.get(R.string.adb_no_response) + com.emrys.mikan.core.adb.AdbShell.lastError
                }
                return@Thread
            }
            main.post {
                extremeShizuku = false
                shizukuNote = Str.get(R.string.adb_disconnected_hint)
            }
        }.start()
    }

    // ---- wireless debugging (the app's own ADB link, no Shizuku needed) ----

    var adbAddress by mutableStateOf(com.emrys.mikan.core.adb.AdbShell.savedAddress(app))
    var adbBusy by mutableStateOf(false)
    var adbMessage by mutableStateOf("")
    var adbPairing by mutableStateOf(false)
        private set

    /**
     * The whole pairing flow: post a notification that finds adbd's pairing port by itself, then
     * let the user type the 6 digits in the shade. No addresses, no port numbers.
     */
    fun startAdbPairing() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            toast(Str.get(R.string.adb_allow_notifications))
            runCatching {
                app.startActivity(
                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, app.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }
        adbPairing = true
        adbMessage = Str.get(R.string.adb_see_notification)
        com.emrys.mikan.core.adb.AdbPairingService.start(app)
        toast(Str.get(R.string.adb_code_in_notification))
        watchPairing()
    }

    private fun watchPairing() {
        Thread {
            repeat(180) {
                if (com.emrys.mikan.core.adb.AdbShell.connected()) {
                    main.post {
                        adbPairing = false
                        adbMessage = Str.get(R.string.adb_paired_connected)
                        refreshShizuku()
                    }
                    return@Thread
                }
                Thread.sleep(1_000)
            }
            main.post {
                adbPairing = false
                refreshShizuku()
            }
        }.apply { isDaemon = true }.start()
    }

    fun cancelAdbPairing() {
        com.emrys.mikan.core.adb.AdbPairingService.stop(app)
        adbPairing = false
        adbMessage = ""
    }

    /** One tap to (re)build the link; the port is looked up automatically. */
    fun adbConnectNow() {
        adbBusy = true
        adbMessage = Str.get(R.string.adb_connecting)
        Thread {
            val err = com.emrys.mikan.core.adb.AdbShell.connectAuto(app, 8_000)
            main.post {
                adbBusy = false
                adbMessage = if (err.isBlank()) Str.get(R.string.adb_connected) else err
                refreshShizuku()
            }
        }.start()
    }

    /** Manual fallback, only reachable from the advanced section of the dialog. */
    fun adbConnect(addr: String) {
        val parts = com.emrys.mikan.core.adb.AdbShell.split(addr)
        if (parts == null) {
            adbMessage = Str.get(R.string.adb_addr_hint)
            return
        }
        adbBusy = true
        adbMessage = Str.get(R.string.adb_connecting)
        adbAddress = addr.trim()
        Thread {
            com.emrys.mikan.core.adb.AdbShell.saveAddress(app, addr)
            val err = com.emrys.mikan.core.adb.AdbShell.connect(app, addr)
            main.post {
                adbBusy = false
                adbMessage = if (err.isBlank()) Str.get(R.string.adb_connected) else Str.get(R.string.connect_failed, err)
                refreshShizuku()
            }
        }.start()
    }

    /** Fallback when DNS-SD does not show up: the port is printed in the system pairing dialog. */
    fun adbPairManual(port: String, code: String) {
        val p = port.filter { it.isDigit() }.toIntOrNull() ?: 0
        if (p <= 0 || code.filter { it.isDigit() }.length != 6) {
            adbMessage = Str.get(R.string.adb_fill_both)
            return
        }
        adbBusy = true
        adbMessage = Str.get(R.string.adb_pairing)
        Thread {
            val err = runCatching { com.emrys.mikan.core.adb.AdbShell.pair(app, "127.0.0.1", p, code.filter { it.isDigit() }) }
                .exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName } ?: ""
            val connectError = if (err.isBlank()) com.emrys.mikan.core.adb.AdbShell.connectAuto(app, 10_000) else ""
            main.post {
                adbBusy = false
                adbMessage = when {
                    err.isNotBlank() -> Str.get(R.string.pair_failed_fmt, err)
                    connectError.isNotBlank() -> Str.get(R.string.pair_ok_connect_failed, connectError)
                    else -> Str.get(R.string.adb_paired_connected)
                }
                refreshShizuku()
            }
        }.start()
    }

    fun adbForget() {
        com.emrys.mikan.core.adb.AdbShell.forget(app)
        adbAddress = ""
        adbMessage = Str.get(R.string.adb_disconnected)
        refreshShizuku()
    }

    fun openWirelessDebugSettings() {
        runCatching {
            app.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { toast(Str.get(R.string.dev_options_failed)) }
    }

    fun enterLockScreen() { lockScreen = true }
    fun exitLockScreen() { lockScreen = false }

    /** Every app with a launcher entry, for the per-app control screen. */
    fun extremeAppList(): List<ExtremeMode.AppEntry> = runCatching { ExtremeMode.allApps(app) }
        .getOrDefault(emptyList())

    /** True when this app will be stopped before a generation. */
    fun isExtremeManaged(entry: ExtremeMode.AppEntry): Boolean {
        whitelistTick
        return ExtremeMode.managed(entry, prefs.extremeOn, prefs.extremeOff)
    }

    /** Flip one app. The choice is stored explicitly, so it survives the system-app default. */
    fun setExtremeManaged(entry: ExtremeMode.AppEntry, on: Boolean) {
        if (entry.locked) return
        val onSet = prefs.extremeOn.toMutableSet()
        val offSet = prefs.extremeOff.toMutableSet()
        if (on) {
            onSet.add(entry.pkg); offSet.remove(entry.pkg)
        } else {
            offSet.add(entry.pkg); onSet.remove(entry.pkg)
        }
        prefs.extremeOn = onSet
        prefs.extremeOff = offSet
        whitelistTick++
    }

    /** Managed / exempt counts, shown on the entry row. */
    fun extremeCounts(): Pair<Int, Int> {
        whitelistTick
        val on = prefs.extremeOn
        val off = prefs.extremeOff
        val list = extremeAppList()
        val managed = list.count { !it.locked && ExtremeMode.managed(it, on, off) }
        return managed to (list.size - managed - list.count { it.locked })
    }

    fun pickExtremeSort(mode: Int) {
        extremeSort = mode.coerceIn(0, 3)
        prefs.extremeSort = extremeSort
    }

    /** 全选 / 全不选：one switch for every row that is not locked. */
    fun setAllExtreme(on: Boolean) {
        val all = extremeAppList().filter { !it.locked }.map { it.pkg }.toSet()
        if (on) {
            prefs.extremeOn = all
            prefs.extremeOff = emptySet()
        } else {
            prefs.extremeOff = all
            prefs.extremeOn = emptySet()
        }
        whitelistTick++
    }

    /** Resident memory per package in KB. Blocking: call it off the main thread. */
    fun extremeMemory(force: Boolean = false): Map<String, Long> =
        runCatching { ExtremeMode.memoryByPackage(app, force) }.getOrDefault(emptyMap())

    fun extremeMemoryDiag(): String = ExtremeMode.memDiag

    fun resetExtremeChoices() {
        prefs.extremeOn = emptySet()
        prefs.extremeOff = emptySet()
        whitelistTick++
    }

    var whitelistTick by mutableStateOf(0)
        private set

    fun updateBigTask(v: Boolean) {
        bigTask = v
        prefs.bigTask = v
    }

    fun updateDeepSearch(v: Boolean) {
        deepSearch = v
        prefs.deepSearch = v
    }

    fun updatePageReader(v: Int) {
        pageReader = v
        prefs.pageReader = v
        toast(if (v == 1) Str.get(R.string.reader_jina_toast) else Str.get(R.string.reader_local_toast))
    }

    fun updateSearchEngine(v: Int) {
        searchEngine = v
        prefs.searchEngine = v
        toast(if (v == 1) Str.get(R.string.engine_searxng_toast) else Str.get(R.string.engine_bing_toast))
    }

    fun updateSearxUrl(v: String) {
        prefs.searxUrl = v.trim()
    }

    fun updateSearchCount(v: Int) {
        prefs.searchCount = v.coerceIn(1, 10)
    }

    fun updateSearchRounds(v: Int) {
        prefs.searchRounds = v.coerceIn(1, 4)
    }

    fun updateAutoLoadModel(on: Boolean) {
        autoLoadModel = on
        prefs.autoLoadModel = on
        toast(if (on) Str.get(R.string.autoload_on_toast) else Str.get(R.string.autoload_off_toast))
    }

    fun updateStartNewChat(v: Boolean) {
        startNewChat = v
        prefs.startNewChat = v
    }

    fun updateAnswerStyle(v: Int) {
        answerStyle = v
        prefs.answerStyle = v
        // keep the output budget in step with the style unless the user tuned it manually
        val budget = when (v) {
            0 -> 512
            2 -> 2048
            else -> 1024
        }
        maxTokens = budget
        prefs.maxTokens = budget
    }

    fun updateSystemPrompt(v: String) {
        systemPrompt = v
        prefs.systemPrompt = v
    }

    fun updatePort(v: Int) {
        port = v.coerceIn(1024, 65535)
        prefs.port = port
    }

    fun updateToken(v: String) {
        apiToken = v
        prefs.apiToken = v
    }

    fun syncApi() {
        apiRunning = ApiState.running
        apiAddress = ApiState.address.ifBlank { ApiState.localIp() }
        port = prefs.port
    }

    fun startApi() {
        if (LlmEngine.loadedPath == null) {
            toast(Str.get(R.string.load_model_first))
            return
        }
        ApiService.start(app)
        prefs.apiEnabled = true
        main.postDelayed({ syncApi() }, 700)
    }

    fun stopApi() {
        ApiService.stop(app)
        prefs.apiEnabled = false
        main.postDelayed({ syncApi() }, 400)
    }

    // ------------------------------------------------------------------ misc

    /** Copies last-crash.txt (written by the crash handler) for bug reports. */
    fun copyCrashLog() {
        val f = File(app.filesDir, "last-crash.txt")
        val txt = if (f.exists()) f.readText() else Str.get(R.string.no_crash_log)
        copy(txt, if (f.exists()) Str.get(R.string.copied_to_clipboard) else Str.get(R.string.no_crash_log))
    }

    fun copy(text: String, label: String = Str.get(R.string.copied)) {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("local-llm", text))
        toast(label)
    }

    fun toast(msg: String) {
        main.post { Toast.makeText(app, msg, Toast.LENGTH_SHORT).show() }
    }

    private fun readTotalRamMb(): Int = runCatching {
        File("/proc/meminfo").useLines { seq ->
            seq.firstOrNull { it.startsWith("MemTotal:") }
                ?.filter { it.isDigit() }?.toLongOrNull()?.div(1024L)?.toInt()
        } ?: 0
    }.getOrDefault(0)

    // ------------------------------------------------------------ battery

    /** Shown once on first launch, then remembered so it never nags again. */
    var showBatteryPrompt by mutableStateOf(!prefs.batteryPromptDone)
        private set

    fun dismissBatteryPrompt() {
        prefs.batteryPromptDone = true
        showBatteryPrompt = false
    }

    fun isBatteryUnrestricted(): Boolean = try {
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(app.packageName)
    } catch (e: Exception) {
        false
    }

    /**
     * Three fallbacks, because HyperOS/MIUI does not always resolve the direct request page:
     * the per-app "no restrictions" dialog, then the global battery list, then app details.
     */
    fun openBatterySettings() {
        if (isBatteryUnrestricted()) {
            toast(Str.get(R.string.battery_whitelisted))
            return
        }
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:" + app.packageName)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val details = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + app.packageName)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        for (intent in listOf(direct, list, details)) {
            val ok = runCatching { app.startActivity(intent) }.isSuccess
            if (ok) return
        }
        toast(Str.get(R.string.battery_page_missing))
    }
}
