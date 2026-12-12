package com.emrys.mikan.core

import com.emrys.mikan.Str

import com.emrys.mikan.R

import java.util.concurrent.atomic.AtomicBoolean

data class ChatMessage(val role: String, val content: String)

data class GenParams(
    val maxTokens: Int = 1024,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val repeatPenalty: Float = 1.1f
)

/**
 * Single-model inference facade shared by the UI and the LAN API.
 * All generation is serialised: only one request runs at a time.
 */
object LlmEngine {

    private val lock = Any()
    private val stopFlag = AtomicBoolean(false)

    @Volatile var loadedPath: String? = null
        private set

    @Volatile var modelDesc: String = ""
        private set

    @Volatile var nCtx: Int = 0
        private set

    @Volatile var paramBillions: Double = 0.0
        private set

    /** Weight bytes reported by llama.cpp, and the KV cache actually allocated. */
    @Volatile var modelBytes: Long = 0
        private set
    @Volatile var stateBytes: Long = 0
        private set

    @Volatile var tokensPerSecond: Float = 0f

    /** Tokens produced in the current run, and when counting started (for the live counter). */
    @Volatile var liveTokens: Int = 0
        private set
    @Volatile private var liveStartNs: Long = 0L

    /** Decode speed right now, sampled by the UI while streaming. 0 until the first tokens land. */
    fun liveSpeed(): Float {
        val started = liveStartNs
        val n = liveTokens
        if (started == 0L || n == 0) return 0f
        val sec = (System.nanoTime() - started) / 1_000_000_000.0
        return if (sec > 0.12) (n / sec).toFloat() else 0f
    }

    val isLoaded: Boolean get() = loadedPath != null

    fun load(path: String, ctxSize: Int, threads: Int, gpuLayers: Int = 0): String? = synchronized(lock) {
        if (loadedPath == path && nCtx == ctxSize) return null
        unloadLocked()
        val err = NativeEngine.load(path, ctxSize, threads, gpuLayers)
        if (err != null) {
            loadedPath = null
            modelDesc = ""
            nCtx = 0
            return err
        }
        loadedPath = path
        val info = NativeEngine.info().split("|")
        modelDesc = info.getOrElse(0) { "" }
        paramBillions = info.getOrNull(2)?.toDoubleOrNull() ?: 0.0
        nCtx = info.getOrNull(3)?.toIntOrNull() ?: ctxSize
        modelBytes = info.getOrNull(4)?.toLongOrNull() ?: 0L
        stateBytes = info.getOrNull(5)?.toLongOrNull() ?: 0L
        null
    }

    fun unload() = synchronized(lock) { unloadLocked() }

    private fun unloadLocked() {
        if (loadedPath != null) NativeEngine.unload()
        loadedPath = null
        modelDesc = ""
        nCtx = 0
        modelBytes = 0
        stateBytes = 0
        paramBillions = 0.0
    }

    fun clearConversation() = synchronized(lock) {
        if (loadedPath != null) NativeEngine.reset()
    }

    /**
     * Blocking generation. [onToken] fires on the calling thread for each streamed piece.
     * Returns the full reply text.
     */
    fun generate(
        messages: List<ChatMessage>,
        params: GenParams,
        onToken: ((String) -> Unit)? = null
    ): String {
        check(loadedPath != null) { Str.get(R.string.err_model_not_loaded) }
        val roles = messages.map { it.role }.toTypedArray()
        val contents = messages.map { it.content }.toTypedArray()

        synchronized(lock) {
            stopFlag.set(false)
            val err = NativeEngine.chat(
                roles, contents,
                params.maxTokens, params.temperature, params.topP,
                params.topK, params.repeatPenalty
            )
            if (err != null) throw IllegalStateException(err)

            val start = System.nanoTime()
            var count = 0
            liveTokens = 0
            liveStartNs = 0L
            val sb = StringBuilder()
            while (!stopFlag.get()) {
                val piece = NativeEngine.nextToken() ?: break
                if (piece.isNotEmpty()) {
                    if (count == 0) liveStartNs = System.nanoTime()
                    sb.append(piece)
                    count++
                    liveTokens = count
                    onToken?.invoke(piece)
                }
            }
            if (count == 0) {
                // A failed decode used to look exactly like "user pressed stop".
                NativeEngine.lastError()?.let { throw IllegalStateException(it) }
            }
            val elapsed = (System.nanoTime() - start) / 1_000_000_000.0
            tokensPerSecond = if (elapsed > 0.05 && count > 0) (count / elapsed).toFloat() else 0f
            liveStartNs = 0L
            return sb.toString()
        }
    }

    fun stop() {
        stopFlag.set(true)
        NativeEngine.stop()
    }
}
