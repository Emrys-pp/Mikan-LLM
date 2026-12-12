package com.emrys.mikan.core

import com.emrys.mikan.Str

import com.emrys.mikan.R

/**
 * Offline speech recognition via whisper.cpp (built as a separate libvoice.so, because
 * whisper.cpp vendors its own ggml that cannot share a CMake project with llama.cpp's copy).
 *
 * Load is lazy: nothing touches the native library until the user actually records something,
 * so a broken .so can never take the app down at launch.
 */
object VoiceEngine {

    private val libReady: Boolean by lazy {
        runCatching { System.loadLibrary("voice") }.isSuccess
    }

    private var handle: Long = 0L
    private var loadedPath: String? = null

    val available: Boolean get() = libReady

    /** null when ready, otherwise a readable error. Cached: reloading is only for a new file. */
    @Synchronized
    fun load(path: String): String? {
        if (!libReady) return Str.get(R.string.err_voice_lib)
        if (handle != 0L && loadedPath == path) return null
        releaseLocked()
        val h = runCatching { nativeInit(path) }.getOrDefault(0L)
        if (h == 0L) return Str.get(R.string.err_voice_model)
        handle = h
        loadedPath = path
        return null
    }

    /**
     * @param lang "" = auto-detect (lets mixed Chinese/English through), "zh" = force Chinese.
     */
    @Synchronized
    fun transcribe(pcm: FloatArray, threads: Int = 4, lang: String = ""): String {
        if (handle == 0L) return ""
        return runCatching { nativeTranscribe(handle, pcm, threads, lang) }.getOrDefault("")
    }

    @Synchronized
    fun release() = releaseLocked()

    private fun releaseLocked() {
        if (handle != 0L) runCatching { nativeFree(handle) }
        handle = 0L
        loadedPath = null
    }

    fun version(): String = runCatching { nativeInfo() }.getOrDefault("")

    private external fun nativeInit(path: String): Long
    private external fun nativeFree(handle: Long)
    private external fun nativeTranscribe(
        handle: Long,
        pcm: FloatArray,
        threads: Int,
        lang: String
    ): String

    private external fun nativeInfo(): String
}
