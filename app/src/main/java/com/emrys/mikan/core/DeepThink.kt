package com.emrys.mikan.core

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

        sink.onPhase(if (creative) "分段" else "拆分")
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
        val unit = if (creative) "段" else "部分"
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
            sink.onPhase(if (creative) "写第 ${i + 1}/$parts 段" else "做第 ${i + 1}/$parts 部分")

            val tail = tailOf(done.joinToString("\n\n") { it.second }, 700)
            val prefix = if (creative) done.joinToString("\n\n") { it.second } else assemble(done)
            val askText = buildString {
                append("任务：").append(question).append("\n\n")
                append("共 $parts $unit：\n").append(outlineText).append('\n')
                if (tail.isNotBlank()) {
                    append("前面已经写到这里（只用来衔接，不要重写）：\n").append(tail).append("\n\n")
                }
                if (snippets.isNotBlank()) append(snippets).append("\n\n")
                append("现在只写第 ").append(i + 1).append(' ').append(unit).append("：").append(outline)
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
            system + "这一次直接写出正文：不要输出思考过程，不要写括号里的说明，不要复述要求。",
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
        val what = if (creative) {
            "把用户要写的东西分成正好 $k 段，按顺序拼起来就是完整作品"
        } else {
            "把用户的任务拆成正好 $k 个部分，按顺序拼起来就是完整答案"
        }
        return "$what。每行写一个部分，说清这一部分具体要产出什么内容（不超过 20 个字），各部分不要重复。" +
            "只要这几行，不要编号，不要解释，不要向用户提问。"
    }

    private fun partPrompt(index: Int, total: Int, budget: Int, creative: Boolean): String {
        val tone = if (creative) "直接叙事，" else ""
        return "你在做第 $index 部分，共 $total 部分。只写这一部分的正文，约 ${(budget * 1.2f).toInt()} 字。${tone}" +
            "不要标题、不要编号、不要写「第几部分」这类字样、不要解释、不要总结全文、不要重写其他部分已经写过的内容。"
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
        "开篇：交代主角、处境，和眼下想要的东西",
        "铺垫：埋一个后面才用得上的伏笔",
        "展开：遇上阻碍，冲突一点点升级",
        "转折：出现意外，主角被迫改变做法",
        "收束：冲突解决，留一句有余味的话"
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