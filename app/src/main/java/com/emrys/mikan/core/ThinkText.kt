package com.emrys.mikan.core

/**
 * Splits a token stream into the model's reasoning (`…`) and the visible answer, so a
 * reasoning model's chain of thought streams into its own fold instead of polluting the reply.
 * Tag characters can be split across tokens, so a few trailing chars are held back each round.
 */
class ThinkSplitter(
    private val onThink: (String) -> Unit,
    private val onBody: (String) -> Unit
) {
    private val pending = StringBuilder()
    private var inThink = false
    private val openTag = "<think"
    private val closeTag = "</think>"

    fun feed(piece: String) {
        pending.append(piece)
        drain(false)
    }

    fun finish() = drain(true)

    private fun drain(final: Boolean) {
        var guard = 0
        while (guard++ < 512) {
            val s = pending.toString()
            if (!inThink) {
                val open = s.indexOf(openTag)
                if (open >= 0) {
                    emitBody(s.substring(0, open))
                    val gt = s.indexOf('>', open)
                    if (gt < 0) {
                        if (!final) { keepFrom(open); return }
                        clear(); return
                    }
                    inThink = true
                    keepFrom(gt + 1)
                    continue
                }
                if (final) { emitBody(s); clear(); return }
                val keep = keepLen(s, listOf(openTag))
                emitBody(s.substring(0, s.length - keep))
                keepFrom(s.length - keep)
                return
            } else {
                val close = s.indexOf(closeTag)
                if (close >= 0) {
                    emitThink(s.substring(0, close))
                    inThink = false
                    keepFrom(close + closeTag.length)
                    continue
                }
                if (final) { emitThink(s); clear(); return }
                val keep = keepLen(s, listOf(closeTag))
                emitThink(s.substring(0, s.length - keep))
                keepFrom(s.length - keep)
                return
            }
        }
    }

    private fun keepFrom(i: Int) {
        val rest = pending.substring(i.coerceIn(0, pending.length))
        pending.setLength(0)
        pending.append(rest)
    }

    private fun clear() {
        pending.setLength(0)
    }

    private fun emitThink(t: String) { if (t.isNotEmpty()) onThink(t) }
    private fun emitBody(t: String) { if (t.isNotEmpty()) onBody(t) }

    /** Length of the longest suffix of [s] that is only the beginning of one of [tags]. */
    private fun keepLen(s: String, tags: List<String>): Int {
        val max = tags.maxOf { it.length } - 1
        for (k in minOf(max, s.length) downTo 1) {
            val tail = s.substring(s.length - k)
            if (tags.any { it.length > k && it.startsWith(tail) }) return k
        }
        return 0
    }
}

/** Removes `…` from a finished string; an unclosed tag drops everything after it. */
fun stripThink(text: String): String {
    if (text.isBlank()) return ""
    val sb = StringBuilder()
    var i = 0
    while (i < text.length) {
        val o = text.indexOf("<think", i)
        if (o < 0) { sb.append(text, i, text.length); break }
        sb.append(text, i, o)
        val c = text.indexOf("</think>", o)
        if (c < 0) break
        i = c + 8
    }
    return sb.toString().trim()
}