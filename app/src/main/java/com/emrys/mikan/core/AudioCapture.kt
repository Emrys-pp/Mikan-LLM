package com.emrys.mikan.core

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.util.Collections

/**
 * Hold-to-talk recorder: 16 kHz mono PCM16, exactly what whisper wants. One buffer out on stop.
 */
class AudioCapture(private val sampleRate: Int = 16_000) {

    private var record: AudioRecord? = null
    private var worker: Thread? = null

    @Volatile
    private var running = false

    private val chunks: MutableList<ShortArray> = Collections.synchronizedList(ArrayList())

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 2, 8192)
            )
        } catch (t: Throwable) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { rec.release() }
            return false
        }
        chunks.clear()
        record = rec
        running = true
        return try {
            rec.startRecording()
            worker = Thread({
                val buf = ShortArray(1600)
                while (running) {
                    val n = try { rec.read(buf, 0, buf.size) } catch (t: Throwable) { -1 }
                    if (n > 0) chunks.add(buf.copyOf(n))
                }
            }, "voice-rec").apply { isDaemon = true; start() }
            true
        } catch (t: Throwable) {
            running = false
            runCatching { rec.release() }
            record = null
            false
        }
    }

    fun stop(): FloatArray {
        if (!running) return FloatArray(0)
        running = false
        runCatching { worker?.join(500) }
        worker = null
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        return drain()
    }

    fun cancel() {
        running = false
        runCatching { worker?.join(300) }
        worker = null
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        chunks.clear()
    }

    fun level(): Float {
        val last = chunks.lastOrNull() ?: return 0f
        var peak = 0
        for (s in last) {
            val v = kotlin.math.abs(s.toInt())
            if (v > peak) peak = v
        }
        return (peak / 32768f).coerceIn(0f, 1f)
    }

    private fun drain(): FloatArray {
        val all = ArrayList<Short>()
        synchronized(chunks) {
            chunks.forEach { c -> for (s in c) all.add(s) }
            chunks.clear()
        }
        val out = FloatArray(all.size)
        for (i in all.indices) out[i] = all[i] / 32768f
        return out
    }
}
