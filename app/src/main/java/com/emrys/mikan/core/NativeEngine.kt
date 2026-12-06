package com.emrys.mikan.core

/**
 * JNI bridge to llama.cpp. All calls are blocking and must be made from a worker thread.
 */
object NativeEngine {

    init {
        System.loadLibrary("native-llm")
        nativeInitBackend()
    }

    @Volatile
    private var handle: Long = 0L

    fun create(): Long {
        handle = nativeCreate()
        return handle
    }

    fun load(path: String, nCtx: Int, threads: Int, gpuLayers: Int = 0): String? =
        nativeLoad(handle, path, nCtx, threads, gpuLayers)

    fun info(): String = if (handle != 0L) nativeInfo(handle) else ""

    fun reset() {
        if (handle != 0L) nativeReset(handle)
    }

    fun chat(
        roles: Array<String>,
        contents: Array<String>,
        maxTokens: Int,
        temp: Float,
        topP: Float,
        topK: Int,
        repeatPenalty: Float
    ): String? = nativeChat(handle, roles, contents, maxTokens, temp, topP, topK, repeatPenalty)

    fun nextToken(): String? = nativeNextToken(handle)

    fun stop() {
        if (handle != 0L) nativeStop(handle)
    }

    fun unload() {
        if (handle != 0L) nativeUnload(handle)
    }

    fun destroy() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    // ---------------------------------------------------------------- native

    external fun nativeCreate(): Long
    external fun nativeInitBackend()
    fun lastError(): String? = nativeLastError(handle)

    external fun nativeLastError(handle: Long): String?

    external fun nativeLoad(
        handle: Long,
        path: String,
        nCtx: Int,
        threads: Int,
        gpuLayers: Int
    ): String?
    external fun nativeInfo(handle: Long): String
    external fun nativeReset(handle: Long)
    external fun nativeChat(
        handle: Long,
        roles: Array<String>,
        contents: Array<String>,
        maxTokens: Int,
        temp: Float,
        topP: Float,
        topK: Int,
        repeatPenalty: Float
    ): String?

    external fun nativeNextToken(handle: Long): String?
    external fun nativeStop(handle: Long)
    external fun nativeUnload(handle: Long)
    external fun nativeDestroy(handle: Long)
}
