package com.emrys.mikan.core

import com.emrys.mikan.data.SearchHit
import com.emrys.mikan.data.WebSearch

/**
 * Three-step "deep search" that gets us closer to what the big assistants do, while staying
 * inside what a 1.5B–3B model on 8GB can afford:
 *
 *  1. rewrite  — the model turns the question into search keywords (raw questions search badly)
 *  2. verify   — the model checks whether the snippets actually answer the question; if not,
 *                rewrite once more with a broader phrasing and merge the second round
 *  3. enrich   — fetch the full text of the top results (a snippet is often one sentence)
 *
 * Extra model calls are tiny (≤48 tokens, ≤8 tokens), so the cost is a few seconds, not a big tax.
 * Every step degrades gracefully: if a rewrite returns junk we fall back to the raw question.
 */
object DeepSearch {

    data class Outcome(
        val hits: List<SearchHit>,
        val rewritten: String,
        val rounds: Int,
        /** Every round came back empty: the caller should answer from the model's own weights. */
        val exhausted: Boolean = false
    )

    fun run(
        question: String,
        engine: Int,
        searxUrl: String,
        count: Int,
        context: String = "",
        reader: Int = 0,
        maxRounds: Int = 2,
        onStage: (String) -> Unit
    ): Outcome {
        val cap = maxRounds.coerceIn(1, 4)
        var query = rewrite(question, null, context)
        var previous = query
        var hits: List<SearchHit> = emptyList()
        var rounds = 0

        // Hard stop after [cap] rounds. A search that keeps coming back empty (obscure topic,
        // region-locked page, engine blocked) must not spin forever — the model answers alone.
        while (rounds < cap) {
            rounds++
            onStage(if (rounds == 1) "正在搜索：$query" else "第 $rounds 轮搜索：$query")
            val got = WebSearch.search(query, engine, searxUrl, count)
            if (got.isNotEmpty()) hits = (hits + got).distinctBy { it.url }.take(count)
            if (hits.isNotEmpty() && enough(question, hits)) break
            if (rounds >= cap) break
            val alt = rewrite(question, previous, context)
            previous = alt
            query = if (alt.isBlank() || alt == query) question else alt
        }

        if (hits.isEmpty()) {
            onStage("")
            return Outcome(emptyList(), query, rounds, exhausted = true)
        }

        onStage("正在读取网页正文")
        hits = hits.mapIndexed { i, h ->
            if (i >= 2) h
            else {
                val body = runCatching { WebSearch.fetchPage(h.url, reader) }.getOrDefault("")
                if (body.isBlank()) h else h.copy(snippet = body)
            }
        }

        onStage("")
        return Outcome(hits, query, rounds)
    }

    // --------------------------------------------------------------- helpers

    private fun rewrite(question: String, previous: String?, context: String = ""): String {
        val sys = buildString {
            append("你是搜索助手。把用户的问题改写成适合搜索引擎的关键词：")
            append("去掉语气词、客套话和问句结构，保留专有名词、时间、地点、数量；")
            append("不超过 20 个字；只输出关键词本身，不要解释、不要引号。")
            if (context.isNotBlank()) {
                append("对话上文（只用来判断主题，不要照抄）：${context.take(160)}。")
                append("如果这次的输入只是追问（比如「详细一点」「举个例子」），")
                append("请结合上文给出真正的主题关键词，不要搜「详细」「具体」这类空词。")
            }
            if (previous != null) append("上一次用的是「$previous」，没有找到有用资料，这次换一种说法。")
        }
        val out = runCatching {
            LlmEngine.generate(
                listOf(ChatMessage("system", sys), ChatMessage("user", question)),
                GenParams(48, 0.3f, 0.9f, 40, 1.05f)
            )
        }.getOrDefault("")
        val line = out.lines().firstOrNull { it.isNotBlank() }
            ?.replace(Regex("[\"'“”‘’《》\\[\\]【】]"), "")
            ?.replace(Regex("^(关键词|搜索词)[:：]\\s*"), "")
            ?.trim()
            .orEmpty()
        return if (line.length in 2..40) line else question
    }

    private fun enough(question: String, hits: List<SearchHit>): Boolean {
        val ctx = hits.take(4).joinToString("\n") { "- ${it.title}：${it.snippet.take(90)}" }
        val sys = "判断下面的搜索摘要是否足以回答用户的问题。只输出一个词：够 或 不够。"
        val user = "问题：$question\n\n搜索摘要：\n$ctx"
        val out = runCatching {
            LlmEngine.generate(
                listOf(ChatMessage("system", sys), ChatMessage("user", user)),
                GenParams(8, 0.1f, 0.9f, 20, 1.0f)
            )
        }.getOrDefault("")
        // only a clear "不够" triggers a second round; anything ambiguous keeps the results
        return !out.contains("不够")
    }
}
