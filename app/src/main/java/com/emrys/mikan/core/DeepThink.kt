package com.emrys.mikan.core

import com.emrys.mikan.Str

import com.emrys.mikan.R

/**
 * The deep-think pipeline, shared by the app UI and the LAN API.
 *
 * One task the small model cannot do in a single shot becomes a sequence of steps it can do one at
 * a time: step 1 splits the deliverable into K parts, every later step produces exactly one part,
 * and the parts are joined in order. Nothing is rewritten later and nothing is boiled down at the
 * end. Reasoning a thinking model emits is separated from the body text.
 */
object DeepThink {

    interface Sink {
        /** Coarse phase label shown next to the spinner ("拆分", "写第 2/4 段"). */
        fun onPhase(text: String) {}

        /** The split succeeded: [parts] are the K part titles, [creative] decides how to join. */
        fun onPlan(parts: List<String>, creative: Boolean) {}

        /** Step 0 is the planning step, 1..K are the parts. status: 0 waiting, 1 running, 2 done. */
        fun onStep(index: Int, status: Int) {}

        /** Streamed reasoning text (for the collapsible think block). */
        fun onReasoning(delta: String) {}

        /** The answer so far, including the part currently being written. */
        fun onAnswer(text: String) {}

        /** Tokens spent so far across every call in the run. */
        fun onTokens(total: Int) {}
    }

    data class Result(val content: String, val tokens: Int, val parts: Int)

    private val CREATIVE = Regex(
        "写|创作|小说|故事|作文|散文|诗|文案|剧本|演讲稿|串词|祝福语|开头|续写",
        RegexOption.IGNORE_CASE
    )

    fun isCreative(q: String): Boolean = CREATIVE.containsMatchIn(q)

    /**
     * Runs the whole pipeline on the calling thread.
     * [snippets] are pre-fetched search excerpts injected into every part (empty when offline).
     */
    fun run(
        question: String,
        steps: Int,
        maxTokens: Int,
        ctxSize: Int,
        snippets: String,
        sink: Sink
    ): Result {
        val creative = isCreative(question)
        val k = (steps - 1).coerceIn(1, 5)
        var used = 0

        sink.onPhase(if (creative) Str.get(R.string.plan_phase_creative) else Str.get(R.string.plan_phase_task))
        val planRaw = ask(
            outlinePrompt(k, creative), question,
            GenParams(maxTokens = 60 * k, temperature = 0.5f, topP = 0.9f, topK = 40, repeatPenalty = 1.05f),
            sink, null
        )
        val parsed = parseOutlines(planRaw)
        val outlines = when {
            parsed.size >= 2 -> parsed.take(k)
            parsed.size == 1 && k == 1 -> parsed
            creative -> defaultOutlines().take(k)
            else -> emptyList()
        }
        if (outlines.isEmpty()) return Result("", 0, 0)

        val parts = outlines.size
        val unit = if (creative) Str.get(R.string.unit_section) else Str.get(R.string.unit_part)
        sink.onPlan(outlines, creative)
        sink.onStep(0, 2)

        val outlineText = buildString {
            outlines.forEachIndexed { i, o -> append(i + 1).append(". ").append(o).append('\n') }
        }
        // Each part is its own call with its own budget, the way sending another message would be:
        // N parts may produce up to N × 单次最大输出, bounded by what the context can still hold.
        val budget = maxTokens.coerceIn(320, (ctxSize / 2).coerceAtLeast(320))
        val done = ArrayList<Pair<String, String>>()

        outlines.forEachIndexed { i, outline ->
            if (Stopped.get()) return@forEachIndexed
            sink.onStep(i + 1, 1)
            sink.onPhase(if (creative) Str.get(R.string.plan_phase_write_section, i + 1, parts)
                    else Str.get(R.string.plan_phase_do_part, i + 1, parts))

            val tail = tailOf(done.joinToString("\n\n") { it.second }, 700)
            val prefix = if (creative) done.joinToString("\n\n") { it.second } else assemble(done)
            val askText = buildString {
                append(Str.get(R.string.plan_task)).append(question).append("\n\n")
                append(Str.get(R.string.plan_total_parts, parts, unit)).append(outlineText).append('\n')
                if (tail.isNotBlank()) {
                    append(Str.get(R.string.plan_tail_hint)).append(tail).append("\n\n")
                }
                if (snippets.isNotBlank()) append(snippets).append("\n\n")
                append(Str.get(R.string.plan_now_write, i + 1, unit, outline))
            }
            val body = ask(
                partPrompt(i + 1, parts, budget, creative), askText,
                GenParams(budget, if (creative) 0.85f else 0.7f, 0.92f, 50, 1.1f),
                sink
            ) { partial ->
                sink.onAnswer(if (prefix.isBlank()) partial else prefix + "\n\n" + partial)
            }
            used += lastTokens
            sink.onTokens(used)

            val clean = stripHeading(body)
            if (clean.isNotBlank()) done.add(outline to clean)
            sink.onStep(i + 1, 2)
            sink.onAnswer(if (creative) done.joinToString("\n\n") { it.second } else assemble(done))
        }

        val content = if (creative) done.joinToString("\n\n") { it.second } else assemble(done)
        return Result(content, used, parts)
    }

    /** Set by the caller to make the loop bail out; generation itself is stopped via LlmEngine. */
    object Stopped {
        @Volatile private var value = false
        fun set(v: Boolean) { value = v }
        fun get(): Boolean = value
    }

    private var lastTokens = 0

    private fun ask(
        system: String,
        user: String,
        params: GenParams,
        sink: Sink,
        onBody: ((String) -> Unit)?
    ): String {
        val first = askOnce(system, user, params, sink, onBody)
        if (first.isNotBlank()) return first
        // A thinking model spent the whole budget inside the reasoning block: ask again plainly.
        sink.onReasoning("\n\n")
        return askOnce(
            system + Str.get(R.string.plan_write_direct),
            user,
            params.copy(maxTokens = (params.maxTokens * 3 / 2).coerceAtMost(1600), temperature = 0.82f),
            sink, onBody
        )
    }

    private fun askOnce(
        system: String,
        user: String,
        params: GenParams,
        sink: Sink,
        onBody: ((String) -> Unit)?
    ): String {
        val body = StringBuilder()
        val split = ThinkSplitter(
            onThink = { t -> sink.onReasoning(t) },
            onBody = { t ->
                body.append(t)
                if (onBody != null) onBody(body.toString())
            }
        )
        LlmEngine.generate(
            listOf(ChatMessage("system", system), ChatMessage("user", user)),
            params
        ) { piece -> split.feed(piece) }
        split.finish()
        lastTokens = LlmEngine.liveTokens
        return stripThink(body.toString())
    }

    /**
     * Non-streaming entry used by callers that only need the final text (API non-stream path keeps
     * the streamed form so the browser can show the think block; the plain helper is for tests).
     */
    fun runSimple(question: String, steps: Int, maxTokens: Int, ctxSize: Int, snippets: String = ""): String =
        run(question, steps, maxTokens, ctxSize, snippets, object : Sink {}).content

    // ------------------------------------------------------------------ text

    private fun assemble(done: List<Pair<String, String>>): String =
        done.mapIndexed { i, (title, text) -> "**${i + 1}. $title**\n\n$text" }.joinToString("\n\n")

    private fun outlinePrompt(k: Int, creative: Boolean): String {
        val what = if (creative) Str.get(R.string.plan_outline_creative, k)
            else Str.get(R.string.plan_outline_task, k)
        return Str.get(R.string.plan_outline_rules_fmt, what)
    }

    private fun partPrompt(index: Int, total: Int, budget: Int, creative: Boolean): String {
        val tone = if (creative) Str.get(R.string.plan_tone_creative) else ""
        return Str.get(R.string.plan_part_prompt, index, total, (budget * 1.2f).toInt(), tone) +
            Str.get(R.string.plan_part_rules)
    }

    private fun parseOutlines(raw: String): List<String> = raw.lines()
        .map { line ->
            line.trim()
                .replace(Regex("^[0-9]+[.、)．]\\s*"), "")
                .replace(Regex("^[-*•]\\s*"), "")
                .replace(Regex("^第?[一二三四五六七八九十]+[、.．]\\s*"), "")
                .trim()
        }
        .filter { it.length in 4..60 && !it.startsWith("```") }
        .distinct()
        .take(5)

    private fun defaultOutlines(): List<String> = listOf(
        Str.get(R.string.outline_1),
        Str.get(R.string.outline_2),
        Str.get(R.string.outline_3),
        Str.get(R.string.outline_4),
        Str.get(R.string.outline_5)
    )

    /** Drops a leading "第一段" / "第 2 部分" line the model likes to add on its own. */
    private fun stripHeading(text: String): String {
        val lines = text.trim().lines().toMutableList()
        while (lines.isNotEmpty() && lines.first().trim().let {
                it.isEmpty() || it.length <= 20 &&
                    Regex("^第\\s*[一二三四五六七八九十0-9]+\\s*[段章部分节]?[：:、\\s．.]").containsMatchIn(it)
            }
        ) lines.removeAt(0)
        return lines.joinToString("\n").trim()
    }

    private fun estimateTokens(s: String): Int {
        if (s.isEmpty()) return 0
        var ascii = 0
        var wide = 0
        for (ch in s) {
            if (ch.code < 128) ascii++ else if (!ch.isWhitespace()) wide++
        }
        return ascii / 4 + wide + 1
    }

    private fun tailOf(text: String, tokenBudget: Int): String {
        if (text.isBlank() || estimateTokens(text) <= tokenBudget) return text
        var lo = 0
        var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (estimateTokens(text.substring(mid)) <= tokenBudget) hi = mid else lo = mid + 1
        }
        return text.substring(lo)
    }
}