package com.emrys.mikan.data

import com.emrys.mikan.Str

import com.emrys.mikan.R

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Whisper ggml models, kept in their own folder so they never show up in the LLM model list.
 */
class VoiceStore(private val context: Context) {

    data class VoiceModel(
        val id: String,
        val name: String,
        val note: String,
        val sizeLabel: String,
        val fileName: String,
        val url: String
    )

    val dir: File get() = File(context.filesDir, "voice").apply { mkdirs() }

    fun fileOf(m: VoiceModel): File = File(dir, m.fileName)

    fun path(m: VoiceModel): String = fileOf(m).absolutePath

    fun isInstalled(m: VoiceModel): Boolean =
        fileOf(m).let { it.exists() && it.length() > 5_000_000 }

    fun installed(): VoiceModel? =
        MODELS.filter { isInstalled(it) }.maxByOrNull { fileOf(it).length() }

    fun delete(m: VoiceModel) {
        runCatching { fileOf(m).delete() }
    }

    /** Range-resumable download. Returns null on success, else an error string. */
    fun download(
        m: VoiceModel,
        onProgress: (Long, Long) -> Unit,
        cancelled: () -> Boolean
    ): String? {
        val target = fileOf(m)
        val part = File(dir, m.fileName + ".part")
        var have = if (part.exists()) part.length() else 0L
        if (target.exists() && target.length() > 5_000_000) return null

        var attempt = 0
        while (attempt < 3) {
            attempt++
            try {
                val conn = (URL(m.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    if (have > 0) setRequestProperty("Range", "bytes=$have-")
                }
                if (conn.responseCode !in 200..299) {
                    conn.disconnect()
                    return "HTTP ${conn.responseCode}"
                }
                val total = if (have > 0) have + conn.contentLengthLong else conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(part, have > 0).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var last = 0L
                        while (true) {
                            if (cancelled()) {
                                conn.disconnect()
                                return Str.get(R.string.cancelled)
                            }
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            have += n
                            val now = System.currentTimeMillis()
                            if (now - last > 200) {
                                last = now
                                onProgress(have, total)
                            }
                        }
                    }
                }
                conn.disconnect()
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) return Str.get(R.string.voice_err_rename)
                return null
            } catch (t: Throwable) {
                if (attempt >= 3) return t.message ?: Str.get(R.string.download_failed)
                have = if (part.exists()) part.length() else 0L
            }
        }
        return Str.get(R.string.download_failed)
    }

    companion object {
        const val MIRROR = "https://hf-mirror.com/ggerganov/whisper.cpp/resolve/main"

        val MODELS = listOf(
            VoiceModel(
                id = "base",
                name = "whisper-base",
                note = Str.get(R.string.voice_note_fast),
                sizeLabel = "57 MB",
                fileName = "ggml-base-q5_1.bin",
                url = "$MIRROR/ggml-base-q5_1.bin"
            ),
            VoiceModel(
                id = "small",
                name = "whisper-small",
                note = Str.get(R.string.voice_note_punct),
                sizeLabel = "181 MB",
                fileName = "ggml-small-q5_1.bin",
                url = "$MIRROR/ggml-small-q5_1.bin"
            )
        )
    }
}
