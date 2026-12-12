package com.emrys.mikan.core

import com.emrys.mikan.R
import com.emrys.mikan.Str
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
            onStage(if (rounds == 1) Str.get(R.string.search_stage_query, query)
                    else Str.get(R.string.search_stage_round, rounds, query))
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

        onStage(Str.get(R.string.search_reading))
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
            append(Str.get(R.string.search_kw_1))
            append(Str.get(R.string.search_kw_2))
            append(Str.get(R.string.search_kw_3))
            if (context.isNotBlank()) {
                append(Str.get(R.string.search_kw_context, context.take(160)))
                append(Str.get(R.string.search_kw_4))
                append(Str.get(R.string.search_kw_5))
            }
            if (previous != null) append(Str.get(R.string.search_kw_prev, previous))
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
        val sys = Str.get(R.string.search_judge)
        val user = Str.get(R.string.search_judge_user, question, ctx)
        val out = runCatching {
            LlmEngine.generate(
                listOf(ChatMessage("system", sys), ChatMessage("user", user)),
                GenParams(8, 0.1f, 0.9f, 20, 1.0f)
            )
        }.getOrDefault("")
        // only a clear "不够" triggers a second round; anything ambiguous keeps the results
        return !out.lowercase().contains(Str.get(R.string.search_not_enough).lowercase())
    }
}
